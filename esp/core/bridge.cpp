#include "bridge.hpp"
#include <algorithm>
#include <cstdio>
#include <cstring>
#include <limits>
namespace canbridge {
static int hex(char c) {
  if (c >= '0' && c <= '9')
    return c - '0';
  if (c >= 'a' && c <= 'f')
    return c - 'a' + 10;
  if (c >= 'A' && c <= 'F')
    return c - 'A' + 10;
  return -1;
}
Frame parseFrame(const Json &j) {
  Frame f;
  auto bus = j.text("bus");
  if (bus != "Confort" && bus != "Chargeur CD")
    throw std::runtime_error("Bus CAN invalide");
  f.bus = bus == "Confort" ? 0 : 1;
  if (!cJSON_IsBool(j.get("extended")))
    throw std::runtime_error("Type CAN absent");
  f.extended = j.boolean("extended");
  f.id = uint32_t(requireInt(j, "id", 0, f.extended ? 0x1fffffff : 0x7ff));
  f.dlc = uint8_t(requireInt(j, "dlc", 0, 8));
  auto data = j.text("data");
  if (!cJSON_IsString(j.get("data")) || data.size() != size_t(f.dlc) * 2)
    throw std::runtime_error("Données/DLC invalides");
  for (int i = 0; i < f.dlc; i++) {
    int a = hex(data[2 * i]), b = hex(data[2 * i + 1]);
    if (a < 0 || b < 0)
      throw std::runtime_error("Octets hexadécimaux invalides");
    f.data[i] = uint8_t((a << 4) | b);
  }
  return f;
}
Json frameJson(const Frame &f, const std::string &boot, bool historical) {
  Json j;
  j.put("type", "can");
  j.put("boot", boot);
  j.put("seq", std::to_string(f.seq));
  j.put("timestamp_us", std::to_string(f.timestamp));
  j.put("bus", f.bus == 0 ? "Confort" : "Chargeur CD");
  j.put("id", int(f.id));
  j.put("extended", f.extended);
  j.put("dlc", int(f.dlc));
  char data[17]{};
  for (int i = 0; i < f.dlc; i++)
    std::snprintf(data + 2 * i, 3, "%02X", f.data[i]);
  j.put("data", data);
  j.put("direction", f.tx ? "tx" : "rx");
  j.put("historical", historical);
  return j;
}
std::vector<std::string> LineFramer::feed(const std::string &bytes) {
  std::vector<std::string> out;
  for (char c : bytes) {
    if (c == '\n') {
      if (!discard_) {
        if (!partial_.empty() && partial_.back() == '\r')
          partial_.pop_back();
        if (!partial_.empty())
          out.push_back(std::move(partial_));
      }
      partial_.clear();
      discard_ = false;
    } else if (!discard_) {
      if (partial_.size() >= 2048) {
        partial_.clear();
        discard_ = true;
        ++dropped_;
      } else
        partial_ += c;
    }
  }
  return out;
}
uint32_t SimulatedCanBackend::random() {
  random_ ^= random_ << 13;
  random_ ^= random_ >> 17;
  random_ ^= random_ << 5;
  return random_;
}
void SimulatedCanBackend::poll(uint64_t now, std::vector<Frame> &out) {
  if (!enabled || now < next_)
    return;
  next_ = now + uint64_t(period_ms) * 1000;
  // Same recipe as Android DbcCatalogue.simulatedFrames: four known + one
  // unknown.
  static const std::pair<uint32_t, uint8_t> defaults[] = {
      {0, 8}, {7, 8}, {8, 3}, {9, 3}, {24, 5}, {54, 8}, {65, 3}, {82, 6}};
  for (int i = 0; i < 4; i++) {
    Frame f;
    if (definitions.empty()) {
      auto d = defaults[random() % 8];
      f.id = d.first;
      f.dlc = d.second;
    } else
      f = definitions[random() % definitions.size()];
    for (int b = 0; b < f.dlc; b++)
      f.data[b] = uint8_t(random());
    out.push_back(f);
  }
  Frame unknown;
  unknown.id = 0x600 + (random() % 0x100);
  unknown.dlc = uint8_t(1 + random() % 8);
  for (int i = 0; i < unknown.dlc; i++)
    unknown.data[i] = uint8_t(random());
  out.push_back(unknown);
  Frame cd;
  cd.bus = 1;
  cd.id = 0x2b0;
  cd.dlc = 4;
  cd.data[0] = 0x10;
  out.push_back(cd);
}
Bridge::Bridge(std::string dir, std::string boot)
    : storage_(std::move(dir)), boot_(std::move(boot)) {
  for (unsigned char c : boot_) randomState_ = (randomState_ ^ c) * 1099511628211ULL;
  if (!randomState_) randomState_ = 1;
  try {
    auto s = storage_.read("presets.json", 65536);
    if (!s.empty()) {
      Json persisted(s);
      requireInt(persisted, "version", 1, 1);
      if (!persisted.get("presets"))
        throw std::runtime_error("Bibliothèque absente");
      Json j(persisted.get("presets"));
      if (!cJSON_IsArray(j.raw()) || cJSON_GetArraySize(j.raw()) > 128)
        throw std::runtime_error("Bibliothèque invalide");
      const cJSON *p;
      cJSON_ArrayForEach(p, j.raw()) {
        Json v(p);
        parseFrame(v);
        if (v.text("name").empty() || v.text("name").size() > 96)
          throw std::runtime_error("Nom invalide");
      }
      presets_ = j.dump();
    }
  } catch (const std::exception &e) {
    storage_.error = e.what();
  }
}
void Bridge::initRing(Frame *mem, size_t cap) {
  if (!mem || !cap)
    throw std::runtime_error("Tampon CAN indisponible");
  ring_ = mem;
  capacity_ = cap;
  count_ = 0;
  latest_ = 0;
}
void Bridge::receive(Frame f) {
  if (!capacity_)
    return;
  f.seq = ++latest_;
  f.timestamp = now_;
  at(f.seq) = f;
  if (count_ < capacity_)
    ++count_;
}
uint64_t Bridge::send(Frame f) {
  if (!capacity_)
    throw std::runtime_error("Tampon non initialisé");
  if (!backend_->send(f))
    throw std::runtime_error("CAN matériel désactivé");
  f.tx = true;
  receive(f);
  return latest_;
}
void Bridge::setKeys(int n) {
  if (gpio_ && !gpio_(uint8_t(n)))
    throw std::runtime_error("GPIO KEY non configurés");
  keys_ = n;
}
uint64_t Bridge::randomBetween(uint64_t min, uint64_t max) {
  if (min == max) return min;
  const uint64_t width = max - min + 1;
  const uint64_t threshold = width ? (uint64_t(0) - width) % width : 0;
  uint64_t sample;
  do {
    randomState_ ^= randomState_ >> 12;
    randomState_ ^= randomState_ << 25;
    randomState_ ^= randomState_ >> 27;
    sample = randomState_ * 2685821657736338717ULL;
  } while (sample < threshold);
  return width ? min + sample % width : sample;
}
std::vector<Bridge::RandomSignal> Bridge::parseRanges(const Json &q, const Frame &frame) const {
  std::vector<RandomSignal> ranges;
  if (!q.has("variations")) return ranges;
  auto array = q.get("variations");
  if (!cJSON_IsArray(array) || cJSON_GetArraySize(array) > 64)
    throw std::runtime_error("Variations périodiques invalides");
  uint64_t occupied = 0;
  const cJSON *entry;
  cJSON_ArrayForEach(entry, array) {
    Json item(entry);
    auto bits = item.get("bits");
    int count = cJSON_GetArraySize(bits);
    if (!cJSON_IsArray(bits) || count < 1 || count > 64 ||
        !cJSON_IsBool(item.get("signed")) || item.text("min").empty() || item.text("max").empty())
      throw std::runtime_error("Signal de variation invalide");
    RandomSignal range;
    uint64_t center = 0;
    for (int i = 0; i < count; ++i) {
      auto bit = cJSON_GetArrayItem(bits, i);
      if (!cJSON_IsNumber(bit) || !std::isfinite(bit->valuedouble) ||
          std::floor(bit->valuedouble) != bit->valuedouble || bit->valuedouble < 0 ||
          bit->valuedouble >= frame.dlc * 8)
        throw std::runtime_error("Bit de variation hors DLC");
      unsigned pos = unsigned(bit->valuedouble);
      if (occupied & (uint64_t(1) << pos))
        throw std::runtime_error("Signaux de variation superposés");
      occupied |= uint64_t(1) << pos;
      range.bits.push_back(uint8_t(pos));
      if ((frame.data[pos / 8] >> (pos % 8)) & 1) center |= uint64_t(1) << i;
    }
    range.min = counter(item, "min"); range.max = counter(item, "max");
    range.bias = item.boolean("signed") ? uint64_t(1) << (count - 1) : 0;
    center ^= range.bias;
    uint64_t maxRaw = count == 64 ? UINT64_MAX : (uint64_t(1) << count) - 1;
    if (range.min > range.max || range.max > maxRaw || center < range.min || center > range.max)
      throw std::runtime_error("Bornes de variation incompatibles avec la trame");
    if (item.has("discrete") && !cJSON_IsBool(item.get("discrete")))
      throw std::runtime_error("Mode discret invalide");
    range.discrete = item.boolean("discrete"); range.current = center;
    if (range.discrete) {
      range.holdMin = requireInt(item, "hold_min", 1, 10000);
      range.holdMax = requireInt(item, "hold_max", range.holdMin, 10000);
      if (item.has("values")) {
        auto values = item.get("values");
        if (!cJSON_IsArray(values) || cJSON_GetArraySize(values) < 1 || cJSON_GetArraySize(values) > 512)
          throw std::runtime_error("Liste d'états invalide");
        const cJSON *value;
        cJSON_ArrayForEach(value, values) {
          if (!cJSON_IsString(value) || !value->valuestring[0])throw std::runtime_error("État invalide");
          Json wrapped; wrapped.put("value", value->valuestring);
          uint64_t n = counter(wrapped, "value");
          if (n < range.min || n > range.max || (!range.values.empty() && n <= range.values.back()))
            throw std::runtime_error("États hors limites ou non triés");
          range.values.push_back(n);
        }
        if (std::find(range.values.begin(), range.values.end(), center) == range.values.end())
          throw std::runtime_error("État initial absent des valeurs autorisées");
      }
    } else if (item.has("values") || item.has("hold_min") || item.has("hold_max"))
      throw std::runtime_error("Rythme réservé aux états discrets");
    ranges.push_back(std::move(range));
  }
  return ranges;
}
void Bridge::tick(uint64_t now) {
  now_ = now;
  std::vector<Frame> frames;
  backend_->poll(now, frames);
  for (auto f : frames)
    receive(f);
  if (periodic_ && now >= nextPeriodic_) {
    nextPeriodic_ = now + uint64_t(periodicMs_) * 1000;
    Frame frame = periodicFrame_;
    for (auto &range : periodicRanges_) {
      uint64_t value;
      if (range.discrete) {
        if (!range.remaining) {
          if (range.started) {
            if (range.values.size() > 1) {
              size_t current = size_t(std::find(range.values.begin(), range.values.end(), range.current) - range.values.begin());
              size_t next = size_t(randomBetween(0, range.values.size() - 2));
              if (next >= current) ++next;
              range.current = range.values[next];
            } else if (range.values.empty() && range.min < range.max) {
              uint64_t next = randomBetween(range.min, range.max - 1);
              if (next >= range.current) ++next;
              range.current = next;
            }
          }
          range.started = true;
          range.remaining = int(randomBetween(range.holdMin, range.holdMax));
        }
        --range.remaining;
        value = range.current;
      } else value = randomBetween(range.min, range.max);
      uint64_t raw = value ^ range.bias;
      for (size_t i = 0; i < range.bits.size(); ++i) {
        unsigned bit = range.bits[i], mask = 1u << (bit % 8);
        frame.data[bit / 8] = uint8_t((frame.data[bit / 8] & ~mask) |
                                     (((raw >> i) & 1u) ? mask : 0));
      }
    }
    send(frame);
  }
}
Json Bridge::hello(const char *type) const {
  Json j;
  j.put("type", type);
  j.put("version", 1);
  j.put("boot", boot_);
  j.put("clock_us", std::to_string(now_));
  j.put("oldest", std::to_string(oldest()));
  j.put("latest", std::to_string(latest_));
  j.put("lost", std::to_string(latest_ - count_));
  j.put("capacity", capacity_);
  j.put("dbc", storage_.dbc().json());
  return j;
}
Json Bridge::status() const {
  auto j = hello("status");
  j.put("backend", backend_->name());
  j.put("simulation", simulated_.enabled);
  j.put("period_ms", simulated_.period_ms);
  j.put("keys", keys_);
  j.put("periodic", periodic_);
  j.put("periodic_random", periodic_ && !periodicRanges_.empty());
  j.put("storage_error", storage_.error);
  return j;
}
std::string Bridge::command(Session &s, const std::string &line) {
  std::string rid;
  try {
    if (line.size() > 2048)
      throw std::runtime_error("Ligne trop longue");
    Json q(line);
    if (!cJSON_IsObject(q.raw()))
      throw std::runtime_error("Objet JSON attendu");
    rid = q.text("rid");
    if (rid.size() > 64)
      throw std::runtime_error("rid trop long");
    auto type = q.text("type");
    Json r;
    r.put("type", "ack");
    r.put("rid", rid);
    if (type == "hello") {
      if (requireInt(q, "version", 1, 1) != 1)
        throw std::runtime_error("Version incompatible");
      uint64_t after = q.text("boot") == boot_ ? counter(q, "after") : 0;
      if (after > latest_)
        after = 0;
      s.connected = true;
      s.ready = false;
      s.sent = after;
      s.acknowledged = after;
      s.replayEnd = latest_;
      return hello().dump();
    }
    if (!s.connected)
      throw std::runtime_error("Handshake requis");
    if (type == "received") {
      auto n = counter(q, "seq", UINT64_MAX);
      if (n > s.sent || n < s.acknowledged)
        throw std::runtime_error("Accusé hors séquence");
      s.acknowledged = n;
      return "";
    }
    if (type == "ping") {
      r.put("type", "pong");
      r.put("clock_us", std::to_string(now_));
    } else if (type == "send")
      r.put("seq", std::to_string(send(parseFrame(q))));
    else if (type == "keys") {
      setKeys(requireInt(q, "value", 0, 15));
      r.put("value", keys_);
    } else if (type == "dbc_info") {
      r.put("type", "dbc_info");
      r.put("dbc", storage_.dbc().json());
    } else if (type == "dbc_begin") {
      storage_.begin({q.text("hash"),
                      size_t(requireInt(q, "size", 1, MaxDbcSize)),
                      size_t(requireInt(q, "compressed", 18, MaxGzipSize))});
      r.put("offset", 0);
    } else if (type == "dbc_chunk") {
      r.put("offset",
            storage_.chunk(size_t(requireInt(q, "offset", 0, MaxGzipSize)),
                           base64Decode(q.text("data"))));
    } else if (type == "dbc_commit") {
      storage_.commit();
      r.put("dbc", storage_.dbc().json());
    } else if (type == "dbc_get") {
      size_t off = size_t(requireInt(q, "offset", 0, MaxGzipSize)),
             len = size_t(requireInt(q, "length", 1, 768));
      auto bytes = storage_.download(off, len);
      r.put("type", "dbc_chunk");
      r.put("offset", off);
      r.put("data", base64Encode(bytes));
      r.put("eof", off + bytes.size() == storage_.dbc().compressed);
      r.put("dbc", storage_.dbc().json());
    } else
      throw std::runtime_error("Commande inconnue");
    return r.dump();
  } catch (const std::exception &e) {
    Json err;
    err.put("type", "error");
    err.put("rid", rid);
    err.put("code", "invalid_or_unavailable");
    err.put("message", e.what());
    return err.dump();
  }
}
std::vector<std::string> Bridge::poll(Session &s, size_t limit) {
  std::vector<std::string> out;
  if (!s.connected || !capacity_)
    return out;
  limit = std::min(limit, size_t(200));
  if (s.sent + 1 < oldest()) {
    auto gap = hello("gap");
    out.push_back(gap.dump());
    s.sent = oldest() - 1;
  }
  for (size_t n = 0; n < limit && s.sent < latest_; n++) {
    const auto &f = at(++s.sent);
    out.push_back(frameJson(f, boot_, f.seq <= s.replayEnd).dump());
  }
  if (!s.ready && s.sent >= s.replayEnd) {
    s.ready = true;
    out.push_back(hello("ready").dump());
  }
  return out;
}
void Bridge::disconnect(Session &s) {
  s = Session{};
  storage_.abort();
  try {
    setKeys(0);
  } catch (...) {
    keys_ = 0;
  }
}
static void validatePresets(const Json &j) {
  if (!cJSON_IsArray(j.raw()) || cJSON_GetArraySize(j.raw()) > 128)
    throw std::runtime_error("128 modèles maximum");
  const cJSON *p;
  cJSON_ArrayForEach(p, j.raw()) {
    Json item(p);
    parseFrame(item);
    auto name = item.text("name");
    if (name.empty() || name.size() > 96)
      throw std::runtime_error("Nom de modèle invalide");
  }
}
static uint64_t queryCounter(const std::string &url, const std::string &key,
                             uint64_t fallback) {
  auto at = url.find_first_of('?');
  if (at == std::string::npos)
    return fallback;
  std::string query = url.substr(at + 1);
  size_t start = 0;
  while (start < query.size()) {
    auto end = query.find('&', start);
    auto entry =
        query.substr(start, end == std::string::npos ? end : end - start);
    if (entry.rfind(key + "=", 0) == 0) {
      Json j;
      j.put("v", entry.substr(key.size() + 1));
      return counter(j, "v");
    }
    if (end == std::string::npos)
      break;
    start = end + 1;
  }
  return fallback;
}
HttpResponse Bridge::http(const std::string &method, const std::string &url,
                          const std::string &body,
                          const std::map<std::string, std::string> &headers) {
  HttpResponse r;
  try {
    auto path = url.substr(0, url.find('?'));
    Json result;
    if (method == "GET" && path == "/api/status")
      result = status();
    else if (method == "GET" && path == "/api/frames") {
      result = status();
      uint64_t after = queryCounter(url, "after", 0),
               limit = std::min(uint64_t(200), queryCounter(url, "limit", 100));
      cJSON *arr = cJSON_CreateArray();
      auto start =
          after >= latest_ ? latest_ + 1 : std::max(after + 1, oldest());
      for (uint64_t i = start; i <= latest_ && i < start + limit; i++) {
        auto f = frameJson(at(i), boot_);
        cJSON_AddItemToArray(arr, cJSON_Duplicate(f.raw(), 1));
      }
      cJSON_AddItemToObject(result.raw(), "frames", arr);
    } else if (method == "POST" && path == "/api/send") {
      Json q(body);
      result.put("seq", std::to_string(send(parseFrame(q))));
    } else if (method == "POST" && path == "/api/keys") {
      Json q(body);
      setKeys(requireInt(q, "value", 0, 15));
      result.put("value", keys_);
    } else if (method == "POST" && path == "/api/backend") {
      Json q(body);
      if (q.text("mode") == "hardware") {
        r.status = 409;
        throw std::runtime_error("CAN matériel désactivé");
      }
      if (q.text("mode") != "simulated")
        throw std::runtime_error("Mode inconnu");
      backend_ = &simulated_;
      result = status();
    } else if (method == "POST" && path == "/api/simulation") {
      Json q(body);
      if (!cJSON_IsBool(q.get("enabled")))
        throw std::runtime_error("enabled booléen requis");
      int period = q.has("period_ms") ? requireInt(q, "period_ms", 20, 60000)
                                      : simulated_.period_ms;
      std::vector<Frame> defs;
      if (q.has("definitions")) {
        auto arr = q.get("definitions");
        if (!cJSON_IsArray(arr) || cJSON_GetArraySize(arr) > 256)
          throw std::runtime_error("256 définitions maximum");
        const cJSON *p;
        cJSON_ArrayForEach(p, arr) {
          Json item(p);
          Frame f;
          f.extended = item.boolean("extended");
          if (!cJSON_IsBool(item.get("extended")))
            throw std::runtime_error("Type CAN requis");
          f.id = uint32_t(
              requireInt(item, "id", 0, f.extended ? 0x1fffffff : 0x7ff));
          f.dlc = uint8_t(requireInt(item, "dlc", 0, 8));
          defs.push_back(f);
        }
      }
      simulated_.enabled = q.boolean("enabled");
      simulated_.period_ms = period;
      if (q.has("definitions"))
        simulated_.definitions = std::move(defs);
      result = status();
    } else if (method == "GET" && path == "/api/presets") {
      r.body = presets_;
      return r;
    } else if (method == "POST" && path == "/api/presets") {
      if (body.size() > 65536)
        throw std::runtime_error("Bibliothèque trop volumineuse");
      Json q(body);
      validatePresets(q);
      auto next = q.dump();
      Json persisted;
      persisted.put("version", 1);
      persisted.put("presets", q);
      if (!storage_.writeAtomic("presets.json", persisted.dump())) {
        r.status = 500;
        throw std::runtime_error(storage_.error);
      }
      presets_ = next;
      r.body = presets_;
      return r;
    } else if (method == "POST" && path == "/api/replay") {
      if (body.size() > 16384) throw std::runtime_error("Variations trop volumineuses");
      Json q(body);
      if (q.boolean("stop")) {
        periodic_ = false;
        periodicRanges_.clear();
      } else {
        Json items(presets_);
        int index =
            requireInt(q, "index", 0, cJSON_GetArraySize(items.raw()) - 1);
        int period = requireInt(q, "period_ms", 20, 60000);
        Frame f = parseFrame(Json(cJSON_GetArrayItem(items.raw(), index)));
        auto ranges = parseRanges(q, f);
        periodicFrame_ = f;
        periodicRanges_ = std::move(ranges);
        periodicMs_ = period;
        nextPeriodic_ = now_;
        periodic_ = true;
      }
      result = status();
    } else if (method == "GET" && path == "/api/dbc") {
      auto m = storage_.dbc();
      if (m.hash.empty()) {
        r.status = 404;
        throw std::runtime_error("Aucune DBC publiée par Android");
      }
      r.type = "application/gzip";
      r.file = storage_.dbcPath();
      r.headers["X-DBC-Hash"] = m.hash;
      r.headers["X-DBC-Size"] = std::to_string(m.size);
      return r;
    } else if (method == "POST" && path == "/api/dbc") {
      auto hash = headers.find("x-dbc-hash"), size = headers.find("x-dbc-size");
      if (hash == headers.end() || size == headers.end())
        throw std::runtime_error("En-têtes DBC requis");
      Json n;
      n.put("n", size->second);
      uint64_t rawSize = counter(n, "n");
      if (rawSize > MaxDbcSize || body.size() > MaxGzipSize)
        throw std::runtime_error("DBC trop volumineuse");
      storage_.begin({hash->second, size_t(rawSize), body.size()});
      try {
        for (size_t off = 0; off < body.size(); off += 768)
          storage_.chunk(off, body.substr(off, 768));
        storage_.commit();
      } catch (...) {
        storage_.abort();
        throw;
      }
      result = storage_.dbc().json();
    } else {
      r.status = 404;
      throw std::runtime_error("Route inconnue");
    }
    r.body = result.dump();
  } catch (const std::exception &e) {
    if (r.status == 200)
      r.status = 400;
    Json error;
    error.put("error", e.what());
    r.body = error.dump();
  }
  return r;
}
} // namespace canbridge
