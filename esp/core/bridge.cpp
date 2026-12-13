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
uint64_t SimulatedCanBackend::between(uint64_t min, uint64_t max) {
  if (min == max) return min;
  const uint64_t width = max - min + 1;
  const uint64_t threshold = width ? (uint64_t(0) - width) % width : 0;
  uint64_t sample;
  do {
    sample = uint64_t(random()) << 32;
    sample |= random();
  } while (sample < threshold);
  return width ? min + sample % width : sample;
}
static SimulatedDefinition rawSimulationDefinition(const Frame &frame) {
  SimulatedDefinition definition;
  definition.frame = frame;
  for (int byte = 0; byte < frame.dlc; ++byte) {
    SignalRange range;
    range.max = 255;
    range.current = frame.data[byte];
    for (int bit = 0; bit < 8; ++bit)
      range.bits.push_back(uint8_t(byte * 8 + bit));
    definition.signals.push_back(std::move(range));
  }
  return definition;
}
SimulatedCanBackend::SimulatedCanBackend() {
  // Explicit raw demonstration when no DBC catalogue has been configured.
  static const std::pair<uint32_t, uint8_t> defaults[] = {
      {0, 8}, {7, 8}, {8, 3}, {9, 3}, {24, 5}, {54, 8}, {65, 3}, {82, 6}, {0x2b0, 4}};
  for (const auto &item : defaults) {
    Frame frame;
    frame.id = item.first;
    frame.dlc = item.second;
    frame.bus = item.first == 0x2b0 ? 1 : 0;
    std::fill(frame.data, frame.data + frame.dlc, uint8_t(127));
    definitions.push_back(rawSimulationDefinition(frame));
  }
}
void SimulatedCanBackend::poll(uint64_t now, std::vector<Frame> &out) {
  if (!enabled || now < next_)
    return;
  next_ = now + uint64_t(period_ms) * 1000;
  for (auto &definition : definitions) {
    for (auto &r : definition.signals) {
      if (!drift_percent || r.min == r.max) continue;
      if (!r.values.empty()) {
        if (r.values.size() < 2) continue;
        size_t old = size_t(std::find(r.values.begin(), r.values.end(), r.current) - r.values.begin());
        size_t next = size_t(between(0, r.values.size() - 2));
        if (next >= old) ++next;
        r.current = r.values[next];
      } else {
        const uint64_t width = r.max - r.min;
        // Avoid overflow for the complete unsigned/signed 64-bit range.
        const uint64_t radius = std::max(uint64_t(1), (width / 100) * drift_percent + (width % 100) * drift_percent / 100);
        const uint64_t low = r.current - std::min(radius, r.current - r.min);
        const uint64_t high = r.current + std::min(radius, r.max - r.current);
        uint64_t value = between(low, high - 1);
        if (value >= r.current) ++value; // Uniform draw excluding the previous value.
        r.current = value;
      }
      const uint64_t raw = r.current ^ r.bias;
      for (size_t i = 0; i < r.bits.size(); ++i) {
        const auto bit = r.bits[i];
        const uint8_t mask = uint8_t(1u << (bit % 8));
        definition.frame.data[bit / 8] = uint8_t((definition.frame.data[bit / 8] & ~mask) | (((raw >> i) & 1) ? mask : 0));
      }
    }
    out.push_back(definition.frame);
    ++sent;
  }
}
Bridge::Bridge(std::string dir, std::string boot)
    : storage_(dir), plugin_(storage_), captures_(dir, boot), boot_(std::move(boot)) {
  for (unsigned char c : boot_) randomState_ = (randomState_ ^ c) * 1099511628211ULL;
  if (!randomState_) randomState_ = 1;
  try {
    auto s = storage_.read("presets.json", 2 * 1024 * 1024);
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
      if (persisted.has("replay_state")) restoreReplays(Json(persisted.get("replay_state")));
    }
  } catch (const std::exception &e) {
    periodicReplays_.clear();
    restoringReplays_ = false;
    storage_.error = e.what();
  }
}
static Json maskBits(uint64_t mask) {
  Json bits("[]");
  for (unsigned bit = 0; bit < 64; ++bit)
    if (mask & (uint64_t(1) << bit)) cJSON_AddItemToArray(bits.raw(), cJSON_CreateNumber(bit));
  return bits;
}
bool Bridge::saveLibraryState(const Json &presets, const std::vector<PeriodicReplay> &replays) {
  Json persisted, groups("[]");
  persisted.put("version", 1);persisted.put("presets", presets);
  for (const auto &replay : replays) {
    Json group, signals("[]");
    group.put("frame", frameJson(replay.frame, ""));
    for (const auto &signal : replay.signals) {
      Json request, variations("[]");
      request.put("index", signal.index);request.put("period_ms", replay.periodMs);
      if (signal.mask) request.put("signal_bits", maskBits(signal.mask));
      if (signal.contextMask) request.put("context_bits", maskBits(signal.contextMask));
      for (const auto &range : signal.ranges) {
        Json variation, bits("[]");
        for (auto bit : range.bits) cJSON_AddItemToArray(bits.raw(), cJSON_CreateNumber(bit));
        variation.put("bits", bits);variation.put("signed", range.bias != 0);
        variation.put("min", std::to_string(range.min));variation.put("max", std::to_string(range.max));
        if (range.discrete) {
          variation.put("discrete", true);
          variation.put("hold_min", range.holdMin);variation.put("hold_max", range.holdMax);
          if (!range.values.empty()) {
            Json values("[]");
            for (auto value : range.values) cJSON_AddItemToArray(values.raw(), cJSON_CreateString(std::to_string(value).c_str()));
            variation.put("values", values);
          }
        }
        cJSON_AddItemToArray(variations.raw(), cJSON_Duplicate(variation.raw(), 1));
      }
      request.put("variations", variations);
      Json entry;entry.put("request", request);entry.put("paused", signal.paused);
      cJSON_AddItemToArray(signals.raw(), cJSON_Duplicate(entry.raw(), 1));
    }
    group.put("signals", signals);
    cJSON_AddItemToArray(groups.raw(), cJSON_Duplicate(group.raw(), 1));
  }
  persisted.put("replay_state", groups);
  auto bytes = persisted.dump();
  if (bytes.size() > 2 * 1024 * 1024) {
    storage_.error = "Configuration de lecture trop volumineuse";return false;
  }
  return storage_.writeAtomic("presets.json", bytes);
}
void Bridge::restoreReplays(const Json &groups) {
  if (!cJSON_IsArray(groups.raw()) || cJSON_GetArraySize(groups.raw()) > 128)
    throw std::runtime_error("Lectures sauvegardées invalides");
  restoringReplays_ = true;
  Json presets(presets_);
  std::vector<bool> claimed(size_t(cJSON_GetArraySize(presets.raw())), false);
  const cJSON *item;
  cJSON_ArrayForEach(item, groups.raw()) {
    Json group(item);
    if (!group.has("frame") || !cJSON_IsArray(group.get("signals")) ||
        cJSON_GetArraySize(group.get("signals")) < 1 || cJSON_GetArraySize(group.get("signals")) > 128)
      throw std::runtime_error("Groupe sauvegardé invalide");
    Frame frame = parseFrame(Json(group.get("frame")));
    for (const auto &existing : periodicReplays_)
      if (existing.frame.bus == frame.bus && existing.frame.id == frame.id && existing.frame.extended == frame.extended)
        throw std::runtime_error("Groupe sauvegardé dupliqué");
    const cJSON *signal;
    cJSON_ArrayForEach(signal, group.get("signals")) {
      Json entry(signal);
      if (!entry.has("request") || !cJSON_IsBool(entry.get("paused")))
        throw std::runtime_error("Lecture sauvegardée invalide");
      Json request(entry.get("request"));
      int index = requireInt(request, "index", 0, int(claimed.size()) - 1);
      if (claimed[size_t(index)]) throw std::runtime_error("Lecture sauvegardée dupliquée");
      claimed[size_t(index)] = true;
      Frame seed = parseFrame(Json(cJSON_GetArrayItem(presets.raw(), index)));
      if (seed.bus != frame.bus || seed.id != frame.id || seed.extended != frame.extended || seed.dlc != frame.dlc)
        throw std::runtime_error("Modèle sauvegardé incompatible avec sa lecture");
      if (request.has("stop") || request.has("reset") || request.has("paused"))
        throw std::runtime_error("Commande sauvegardée invalide");
      auto response = http("POST", "/api/replay", request.dump());
      if (response.status != 200) throw std::runtime_error("Réglages de lecture sauvegardés invalides");
      Json pause;pause.put("index", requireInt(request, "index", 0, 127));pause.put("paused", entry.boolean("paused"));
      if (http("POST", "/api/replay", pause.dump()).status != 200)
        throw std::runtime_error("Pause sauvegardée invalide");
    }
    auto &replay = periodicReplays_.back();
    if (replay.frame.bus != frame.bus || replay.frame.id != frame.id ||
        replay.frame.extended != frame.extended || replay.frame.dlc != frame.dlc)
      throw std::runtime_error("Trame de lecture sauvegardée incompatible");
    replay.frame = frame;
  }
  restoringReplays_ = false;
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
  f.timestamp = f.timestamp ? std::min(f.timestamp, now_) : now_;
  plugin_.receive(f, now_);
  at(f.seq) = f;
  if (count_ < capacity_)
    ++count_;
  if (captureEligible())
    captures_.append(frameJson(f, boot_, true).dump() + "\n", f.seq, now_);
}
void Bridge::enableAutonomousCapture() {
  autonomousCapture_ = true;
  try {
    captures_.prepare();
  } catch (const std::exception &e) {
    captures_.error = e.what();
  }
}
void Bridge::setUsbHost(bool connected) {
  if (connected && !usbHost_)
    captures_.seal();
  usbHost_ = connected;
}
uint64_t Bridge::send(Frame f, bool simulatedVehicle) {
  if (!capacity_)
    throw std::runtime_error("Tampon non initialisé");
  const bool incoming = simulatedVehicle && backend_ == &simulated_;
  if (!backendStarted_ || (!incoming && (!backend_->writable() || !backend_->send(f)))) {
    backendRunError_ = backend_->error();
    if (backendRunError_.empty())
      backendRunError_ = "CAN indisponible ou emission non confirmee";
    throw std::runtime_error(backendRunError_);
  }
  backendRunError_.clear();
  f.tx = !incoming;
  f.timestamp =
      0; // A new TX or injected RX must not inherit an old model's time.
  receive(f);
  return latest_;
}
bool Bridge::selectBackend(CanBackend &next) {
  if (&next == backend_ && &next == &simulated_)
    return true;
  // Finish only the previous physical data before switching sources. Never
  // keep an open physical segment around while simulation is selected.
  captures_.seal();
  // A replay configured on one source must never migrate onto another bus.
  periodicReplays_.clear();
  simulated_.enabled = false;
  plugin_.backendChanged(next.name());
  backend_->stop();
  backend_ = &next;
  backendRunError_.clear();
  backendStarted_ = backend_->start();
  if (!backendStarted_)
    backendRunError_ = backend_->error();
  return backendStarted_;
}
bool Bridge::setHardwareBackend(CanBackend &backend) {
  hardware_ = &backend;
  return selectBackend(backend);
}
void Bridge::setKeys(int n) {
  if (gpio_ && !gpio_(uint8_t(n)))
    throw std::runtime_error("GPIO KEY non configurés");
  keys_ = n;
  keysPulseActive_ = keysReleasePending_ = false;
  keysPulseUntil_ = 0;
  keysError_.clear();
}
void Bridge::releaseKeys() {
  // An expired/disconnected lease must never survive as another timed press.
  keysPulseActive_ = false;
  keysPulseUntil_ = 0;
  keysReleasePending_ = true;
  try {
    setKeys(0);
  } catch (const std::exception &e) {
    // Keep the last confirmed mask, and retry zero on subsequent ticks.
    keysError_ = e.what();
  }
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
static uint64_t replayMask(const Json &q, const char *name, const Frame &frame) {
  if (!q.has(name)) return 0;
  auto array = q.get(name);
  if (!cJSON_IsArray(array) || cJSON_GetArraySize(array) > 64)
    throw std::runtime_error("Masque de signal invalide");
  uint64_t mask = 0;
  const cJSON *bit;
  cJSON_ArrayForEach(bit, array) {
    if (!cJSON_IsNumber(bit) || !std::isfinite(bit->valuedouble) ||
        std::floor(bit->valuedouble) != bit->valuedouble || bit->valuedouble < 0 ||
        bit->valuedouble >= frame.dlc * 8)
      throw std::runtime_error("Bit du signal hors DLC");
    uint64_t flag = uint64_t(1) << unsigned(bit->valuedouble);
    if (mask & flag) throw std::runtime_error("Bits du signal dupliqués");
    mask |= flag;
  }
  return mask;
}
void Bridge::tick(uint64_t now) {
  now_ = now;
  if (captureEligible())
    captures_.tick(now);
  if (keysReleasePending_ || (keysPulseActive_ && now >= keysPulseUntil_))
    releaseKeys();
  std::vector<Frame> frames;
  if (backendStarted_)
    backend_->poll(now, frames);
  for (auto f : frames)
    receive(f);
  plugin_.tick(now, backend_->name(), backendStarted_ && backend_->writable(),
               [&](const Frame &f) { send(f); });
  for (auto &replay : periodicReplays_) {
    if (now < replay.next || std::none_of(replay.signals.begin(), replay.signals.end(),
        [](const ReplaySignal &s) { return !s.paused; })) continue;
    replay.next = now + uint64_t(replay.periodMs) * 1000;
    Frame frame = replay.frame;
    for (auto &signal : replay.signals) {
      if (signal.paused) continue;
      for (auto &range : signal.ranges) {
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
    }
    try {
      send(frame, true);
      replay.frame = frame; // Paused fields keep their last emitted value.
    } catch (const std::exception &e) {
      backendRunError_ = e.what();
      // Stop retries after a physical TX error/uncertain result. Explicit
      // resume is required; ticks never crash or automatically repeat that
      // command.
      for (auto &group : periodicReplays_)
        for (auto &signal : group.signals)
          signal.paused = true;
      break;
    }
  }
}
Json Bridge::hello(const char *type) const {
  Json j;
  j.put("type", type);
  if (firmwareInfo_.has("chip_family")) {
    j.put("firmware", firmwareInfo_);
    j.put("firmware_update", true);
  }
  j.put("version", 1);
  j.put("boot", boot_);
  j.put("clock_us", std::to_string(now_));
  j.put("oldest", std::to_string(oldest()));
  j.put("latest", std::to_string(latest_));
  j.put("lost", std::to_string(latest_ - count_));
  j.put("capacity", capacity_);
  j.put("dbc", storage_.dbc().json());
  j.put("key_pulse", true);
  j.put("capture_gzip", true);
  j.put("esp_plugins", true);
  j.put("esp_plugins_version", 2);
  j.put("plugin_logs", true);
  j.put("vehicle_simulation_rx", true);
  j.put("plugin_count", plugin_.size());
  j.put("plugin_collection_error", plugin_.error());
  j.put("plugin", plugin_.info());
  return j;
}
Json Bridge::status() const {
  auto j = hello("status");
  j.put("backend", backend_->name());
  j.put("backend_ready", backendStarted_);
  j.put("backend_writable", backendStarted_ && backend_->writable());
  j.put("backend_error",
        backendRunError_.empty() ? backend_->error() : backendRunError_);
  if (hardware_)
    j.put("can_hardware", hardware_->diagnostics());
  j.put("simulation", simulated_.enabled);
  j.put("period_ms", simulated_.period_ms);
  j.put("simulation_drift", true);
  j.put("drift_percent", simulated_.drift_percent);
  j.put("simulation_sent", std::to_string(simulated_.sent));
  j.put("simulation_definitions", int(simulated_.definitions.size()));
  size_t simulatedSignals = 0;
  for (const auto &definition : simulated_.definitions) simulatedSignals += definition.signals.size();
  j.put("simulation_signals", int(simulatedSignals));
  j.put("keys", keys_);
  j.put("keys_pulse_active", keysPulseActive_);
  j.put("keys_release_pending", keysReleasePending_);
  j.put("keys_error", keysError_);
  j.put("replay_reset", true);
  bool randomized = false;
  int activeGroups = 0;
  Json replays("[]");
  for (const auto &replay : periodicReplays_) {
    bool active = false;
    for (const auto &signal : replay.signals) {
      active |= !signal.paused;
      randomized |= !signal.paused && !signal.ranges.empty();
      Json entry;entry.put("index", signal.index);entry.put("paused", signal.paused);
      cJSON_AddItemToArray(replays.raw(), cJSON_Duplicate(entry.raw(), 1));
    }
    activeGroups += active ? 1 : 0;
  }
  j.put("periodic", activeGroups != 0);
  j.put("periodic_random", randomized);
  j.put("periodic_groups", activeGroups);
  j.put("replays", replays);
  j.put("storage_error", storage_.error);
  j.put("capture_autonomous", captureEligible());
  j.put("capture_error", captures_.error);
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
      r.put("seq", std::to_string(send(parseFrame(q), true)));
    else if (type == "keys") {
      setKeys(requireInt(q, "value", 0, 15));
      r.put("value", keys_);
    } else if (type == "keys_pulse") {
      const int value = requireInt(q, "value", 1, 15);
      const int duration = requireInt(q, "duration_ms", 1, 5000);
      const uint64_t interval = uint64_t(duration) * 1000;
      if (keysPulseActive_ || keysReleasePending_ || keys_ != 0)
        throw std::runtime_error("Sorties KEY déjà actives");
      if (now_ > std::numeric_limits<uint64_t>::max() - interval)
        throw std::runtime_error("Échéance KEY hors limites");
      try {
        setKeys(value);
      } catch (...) {
        // A GPIO adapter may have changed some pins before rejecting the mask.
        releaseKeys();
        throw;
      }
      keysPulseActive_ = true;
      keysPulseUntil_ = now_ + interval;
      r.put("value", value);
      r.put("duration_ms", duration);
    } else if (type.rfind("plugin_", 0) == 0) {
      Json request(q);
      if(type=="plugin_log"&&q.text("boot")!=boot_)request.put("after","0");
      r = plugin_.command(type, request, backend_->name(), backendStarted_ && backend_->writable());
      if(type=="plugin_log")r.put("boot",boot_);
      r.put("rid", rid);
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
    } else if (type == "capture_next") {
      r = captures_.next(q.text("after"));
      r.put("type", "capture_info");
      r.put("rid", rid);
    } else if (type == "capture_get") {
      bool eof = false;
      auto off = size_t(requireInt(q, "offset", 0, MaxCaptureGzip));
      auto bytes = captures_.read(q.text("name"), off,
                                  size_t(requireInt(q, "length", 1, 768)), eof);
      r.put("type", "capture_chunk");
      r.put("name", q.text("name"));
      r.put("offset", off);
      r.put("data", base64Encode(bytes));
      r.put("eof", eof);
    } else if (type == "capture_delete") {
      captures_.erase(q.text("name"), q.text("sha256"));
      r.put("name", q.text("name"));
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
  plugin_.abortUpload();
  releaseKeys();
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
      result.put("seq", std::to_string(send(parseFrame(q), true)));
    } else if (method == "POST" && path == "/api/keys") {
      Json q(body);
      setKeys(requireInt(q, "value", 0, 15));
      result.put("value", keys_);
    } else if (method == "POST" && path == "/api/backend") {
      Json q(body);
      if (q.text("mode") == "hardware") {
        if (!hardware_ || !selectBackend(*hardware_)) {
          r.status = 409;
          throw std::runtime_error(
              hardware_ ? hardware_->error()
                        : "CAN physique indisponible sur cette plateforme");
        }
      } else if (q.text("mode") == "simulated")
        selectBackend(simulated_);
      else
        throw std::runtime_error("Mode inconnu");
      result = status();
    } else if (method == "POST" && path == "/api/simulation") {
      Json q(body);
      if (!cJSON_IsBool(q.get("enabled")))
        throw std::runtime_error("enabled booléen requis");
      if (q.boolean("enabled") && backend_ != &simulated_) {
        r.status = 409;
        throw std::runtime_error(
            "Selectionnez explicitement le simulateur avant de le demarrer");
      }
      int period = q.has("period_ms") ? requireInt(q, "period_ms", 20, 60000)
                                      : simulated_.period_ms;
      int drift = q.has("drift_percent") ? requireInt(q, "drift_percent", 0, 100)
                                          : simulated_.drift_percent;
      std::vector<SimulatedDefinition> defs;
      if (q.has("definitions")) {
        auto arr = q.get("definitions");
        if (!cJSON_IsArray(arr) || cJSON_GetArraySize(arr) < 1 || cJSON_GetArraySize(arr) > 4096)
          throw std::runtime_error("1 à 4096 définitions requises");
        const cJSON *p;
        cJSON_ArrayForEach(p, arr) {
          Json item(p);
          SimulatedDefinition definition;
          Frame &f = definition.frame;
          f.extended = item.boolean("extended");
          if (!cJSON_IsBool(item.get("extended")))
            throw std::runtime_error("Type CAN requis");
          f.id = uint32_t(
              requireInt(item, "id", 0, f.extended ? 0x1fffffff : 0x7ff));
          f.dlc = uint8_t(requireInt(item, "dlc", 0, 8));
          if (item.has("data")) f = parseFrame(item);
          definition.signals = parseRanges(item, f);
          // Legacy clients supply only ID/DLC: simulate bytes, never parse a DBC here.
          if (!item.has("variations")) definition = rawSimulationDefinition(f);
          defs.push_back(std::move(definition));
        }
      }
      if (q.boolean("enabled") && !simulated_.enabled) simulated_.reset();
      simulated_.enabled = q.boolean("enabled");
      simulated_.period_ms = period;
      simulated_.drift_percent = drift;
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
      // Reindex unchanged models before persistence; edited/deleted ones stop only
      // their own replay. A failed save must leave all live configurations intact.
      Json previous(presets_);
      const int oldCount = cJSON_GetArraySize(previous.raw()), newCount = cJSON_GetArraySize(q.raw());
      std::vector<int> remap(size_t(oldCount), -1);
      std::vector<bool> claimed(size_t(newCount), false);
      // Reserve unchanged positions first, so identical presets do not steal
      // playback from another card. Remaining moves are matched one-to-one.
      for (int i = 0; i < oldCount && i < newCount; ++i)
        if (cJSON_Compare(cJSON_GetArrayItem(previous.raw(), i), cJSON_GetArrayItem(q.raw(), i), true)) {
          remap[size_t(i)] = i;claimed[size_t(i)] = true;
        }
      for (int i = 0; i < oldCount; ++i) if (remap[size_t(i)] < 0)
        for (int n = 0; n < newCount; ++n)
          if (!claimed[size_t(n)] && cJSON_Compare(cJSON_GetArrayItem(previous.raw(), i), cJSON_GetArrayItem(q.raw(), n), true)) {
            remap[size_t(i)] = n;claimed[size_t(n)] = true;break;
          }
      auto nextReplays = periodicReplays_;
      for (auto &replay : nextReplays) {
        for (auto &signal : replay.signals) signal.index = remap.at(size_t(signal.index));
        replay.signals.erase(std::remove_if(replay.signals.begin(), replay.signals.end(),
          [](const ReplaySignal &s) { return s.index < 0; }), replay.signals.end());
        replay.contextMask = 0;
        for (const auto &signal : replay.signals) replay.contextMask |= signal.contextMask;
      }
      nextReplays.erase(std::remove_if(nextReplays.begin(), nextReplays.end(),
        [](const PeriodicReplay &r) { return r.signals.empty(); }), nextReplays.end());
      if (!saveLibraryState(q, nextReplays)) {
        r.status = 500;
        throw std::runtime_error(storage_.error);
      }
      presets_ = next;
      periodicReplays_ = std::move(nextReplays);
      r.body = presets_;
      return r;
    } else if (method == "POST" && path == "/api/replay") {
      if (body.size() > 16384) throw std::runtime_error("Variations trop volumineuses");
      Json q(body);
      if (!restoringReplays_ && !q.boolean("stop") && !q.boolean("paused") &&
          (!backendStarted_ || !backend_->writable()))
        throw std::runtime_error(
            "Emission CAN indisponible : ecoute seule ou source non prete");
      auto previousReplays = periodicReplays_;
      Frame resetFrame;
      bool emitReset = false, saved = false;
      try {
      if (q.boolean("stop")) {
        periodicReplays_.clear();
      } else if (q.has("reset")) {
        if (!cJSON_IsTrue(q.get("reset"))) throw std::runtime_error("Reset invalide");
        Json items(presets_);
        int index = requireInt(q, "index", 0, cJSON_GetArraySize(items.raw()) - 1);
        Json preset(cJSON_GetArrayItem(items.raw(), index));
        preset.put("data", q.text("data"));
        const Frame zero = parseFrame(preset);
        const uint64_t mask = replayMask(q, "signal_bits", zero);
        if (q.has("signal_bits") && !mask) throw std::runtime_error("Masque du signal vide");
        const uint64_t context = replayMask(q, "context_bits", zero);
        if (context & mask) throw std::runtime_error("Signal et multiplexeur superposés");
        auto found = std::find_if(periodicReplays_.begin(), periodicReplays_.end(),
          [&](const PeriodicReplay &r) { return r.frame.bus == zero.bus &&
            r.frame.id == zero.id && r.frame.extended == zero.extended; });
        Frame frame = zero;
        PeriodicReplay next;
        if (found != periodicReplays_.end()) {
          next = *found;
          if (next.frame.dlc != zero.dlc) throw std::runtime_error("DLC incompatible avec le groupe périodique");
          if (mask && next.dbcHash != preset.text("dbc_hash"))
            throw std::runtime_error("DBC incompatible avec le groupe périodique");
          if (mask & next.contextMask) throw std::runtime_error("Multiplexeur verrouillé dans le groupe");
          for (unsigned bit = 0; bit < unsigned(zero.dlc) * 8; ++bit)
            if ((context & (uint64_t(1) << bit)) &&
                ((next.frame.data[bit / 8] ^ zero.data[bit / 8]) & (1u << (bit % 8))))
              throw std::runtime_error("Multiplexeurs incompatibles avec le groupe");
          for (auto &signal : next.signals) {
            if (mask && signal.mask && (mask & signal.mask) && mask != signal.mask)
              throw std::runtime_error("Signaux périodiques superposés");
            if (!mask || !signal.mask || (signal.mask & mask)) {
              // A raw replay owns the whole frame; do not silently stop unrelated fields.
              if (mask && !signal.mask) throw std::runtime_error("Arrêtez le rejeu brut avant de réinitialiser un signal");
              signal.paused = true;
              for (auto &range : signal.ranges) { range.started = false;range.remaining = 0; }
            }
          }
          frame = next.frame;
        } else if (mask) {
          // With no replay, preserve the most recent bus context, not stale preset bits.
          for (uint64_t seq = latest_; count_ && seq >= oldest() && seq; --seq) {
            const auto &last = at(seq);
            if (last.bus == zero.bus && last.id == zero.id && last.extended == zero.extended) {
              if (last.dlc != zero.dlc) throw std::runtime_error("DLC de la dernière trame incompatible");
              frame = last;break;
            }
          }
        }
        for (unsigned bit = 0; bit < unsigned(zero.dlc) * 8; ++bit)
          if ((context & (uint64_t(1) << bit)) &&
              ((frame.data[bit / 8] ^ zero.data[bit / 8]) & (1u << (bit % 8))))
            throw std::runtime_error("Multiplexeur de la dernière trame incompatible");
        for (unsigned bit = 0; bit < unsigned(zero.dlc) * 8; ++bit) {
          unsigned flag = 1u << (bit % 8);
          if (!mask || (mask & (uint64_t(1) << bit)))
            frame.data[bit / 8] = uint8_t((frame.data[bit / 8] & ~flag) | (zero.data[bit / 8] & flag));
        }
        if (!capacity_) throw std::runtime_error("Tampon non initialisé");
        // Persist before emitting, so a failed save cannot send an uncommitted zero.
        resetFrame = frame;emitReset = true;
        if (found != periodicReplays_.end()) { next.frame = frame;*found = std::move(next); }
      } else if (q.has("paused")) {
        if (!cJSON_IsBool(q.get("paused"))) throw std::runtime_error("Pause invalide");
        Json items(presets_);
        int index = requireInt(q, "index", 0, cJSON_GetArraySize(items.raw()) - 1);
        bool found = false;
        for (auto &replay : periodicReplays_) for (auto &signal : replay.signals)
          if (signal.index == index) {
            if (signal.paused && !q.boolean("paused")) replay.next = now_;
            signal.paused = q.boolean("paused");found = true;
          }
        if (!found) { r.status = 409;throw std::runtime_error("Modèle périodique non configuré"); }
      } else {
        Json items(presets_);
        int index =
            requireInt(q, "index", 0, cJSON_GetArraySize(items.raw()) - 1);
        int period = requireInt(q, "period_ms", 20, 60000);
        Json preset(cJSON_GetArrayItem(items.raw(), index));
        Frame f = parseFrame(preset);
        auto ranges = parseRanges(q, f);
        const uint64_t mask = replayMask(q, "signal_bits", f);
        const uint64_t context = replayMask(q, "context_bits", f);
        if (q.has("signal_bits") && !mask)
          throw std::runtime_error("Masque du signal vide");
        if (context && !mask) throw std::runtime_error("Contexte sans signal");
        for (const auto &range : ranges) for (auto bit : range.bits) {
          if (mask && !(mask & (uint64_t(1) << bit)))
            throw std::runtime_error("Variation hors du signal sélectionné");
          if (context & (uint64_t(1) << bit))
            throw std::runtime_error("Le multiplexeur doit rester fixe");
        }
        auto found = std::find_if(periodicReplays_.begin(), periodicReplays_.end(),
          [&](const PeriodicReplay &r) { return r.frame.bus == f.bus &&
            r.frame.id == f.id && r.frame.extended == f.extended; });
        if (found == periodicReplays_.end() && periodicReplays_.size() >= 128)
          throw std::runtime_error("Trop de groupes périodiques");
        // Validate and modify a copy: failures must leave every live schedule intact.
        PeriodicReplay next;
        if (mask && found != periodicReplays_.end()) {
          next = *found;
          if (next.frame.dlc != f.dlc)
            throw std::runtime_error("DLC incompatible avec le groupe périodique");
          if (next.dbcHash != preset.text("dbc_hash"))
            throw std::runtime_error("DBC incompatible avec le groupe périodique");
          uint64_t locked = next.contextMask | context;
          for (unsigned bit = 0; bit < unsigned(f.dlc) * 8; ++bit)
            if ((locked & (uint64_t(1) << bit)) &&
                ((next.frame.data[bit / 8] ^ f.data[bit / 8]) & (1u << (bit % 8))))
              throw std::runtime_error("Multiplexeurs incompatibles avec le groupe");
          for (const auto &signal : next.signals) {
            if (signal.index == index && signal.mask != mask)
              throw std::runtime_error("Arrêtez ce modèle avant de changer son masque");
            if (!signal.mask && !signal.ranges.empty())
              throw std::runtime_error("Arrêtez le rejeu brut variable avant de fusionner des signaux");
            if ((signal.mask & mask) && signal.mask != mask)
              throw std::runtime_error("Signaux périodiques superposés");
            for (const auto &range : signal.ranges) for (auto bit : range.bits)
              if (context & (uint64_t(1) << bit))
                throw std::runtime_error("Multiplexeur déjà variable dans le groupe");
          }
          for (const auto &range : ranges) for (auto bit : range.bits)
            if (next.contextMask & (uint64_t(1) << bit))
              throw std::runtime_error("Multiplexeur verrouillé dans le groupe");
          next.signals.erase(std::remove_if(next.signals.begin(), next.signals.end(),
            [&](const ReplaySignal &s) { return s.mask == mask; }), next.signals.end());
          for (unsigned bit = 0; bit < unsigned(f.dlc) * 8; ++bit) {
            unsigned flag = 1u << (bit % 8);
            if (mask & (uint64_t(1) << bit))
              next.frame.data[bit / 8] = uint8_t((next.frame.data[bit / 8] & ~flag) |
                                                            (f.data[bit / 8] & flag));
          }
        } else {
          next.frame = f;
          next.dbcHash = preset.text("dbc_hash");
        }
        next.contextMask |= context;
        next.signals.push_back({mask, context, index, false, std::move(ranges)});
        next.periodMs = period;
        next.next = now_;
        if (found == periodicReplays_.end()) periodicReplays_.push_back(std::move(next));
        else *found = std::move(next);
      }
      if (!restoringReplays_) {
        if (!saveLibraryState(Json(presets_), periodicReplays_)) {
          r.status = 500;throw std::runtime_error(storage_.error);
        }
        saved = true;
      }
      if (emitReset) send(resetFrame, true);
      } catch (...) {
        periodicReplays_ = std::move(previousReplays);
        if (saved) saveLibraryState(Json(presets_), periodicReplays_);
        throw;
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
