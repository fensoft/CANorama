#include "storage.hpp"
#include "miniz.h"
#include "sha256.hpp"
#include <array>
#include <cerrno>
#include <cstring>
#include <memory>
#ifdef _WIN32
#include <windows.h>
#endif
namespace canbridge {
static void fail(const char *m) { throw std::runtime_error(m); }
static bool replaceFile(const std::string &a, const std::string &b) {
#ifdef _WIN32
  return MoveFileExA(a.c_str(), b.c_str(),
                     MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH) != 0;
#else
  return std::rename(a.c_str(), b.c_str()) == 0;
#endif
}
static const char *b64 =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
std::string base64Encode(const std::string &s) {
  std::string r;
  for (size_t i = 0; i < s.size(); i += 3) {
    uint32_t n = uint8_t(s[i]) << 16;
    if (i + 1 < s.size())
      n |= uint8_t(s[i + 1]) << 8;
    if (i + 2 < s.size())
      n |= uint8_t(s[i + 2]);
    r += b64[n >> 18];
    r += b64[(n >> 12) & 63];
    r += i + 1 < s.size() ? b64[(n >> 6) & 63] : '=';
    r += i + 2 < s.size() ? b64[n & 63] : '=';
  }
  return r;
}
std::string base64Decode(const std::string &s) {
  if (s.size() % 4 || s.size() > 1024)
    fail("Bloc base64 invalide");
  std::string out;
  for (size_t i = 0; i < s.size(); i += 4) {
    uint32_t n = 0;
    int pad = 0;
    for (int j = 0; j < 4; j++) {
      char c = s[i + j];
      const char *p = c ? std::strchr(b64, c) : nullptr;
      if (c == '=') {
        if (j < 2 || i + 4 != s.size())
          fail("Padding base64 invalide");
        ++pad;
        n <<= 6;
      } else {
        if (!p || pad)
          fail("Base64 invalide");
        n = (n << 6) | uint32_t(p - b64);
      }
    }
    if (pad > 2 || (pad == 1 && (n & 0xff)) || (pad == 2 && (n & 0xffff)))
      fail("Padding base64 invalide");
    out += char(n >> 16);
    if (pad < 2)
      out += char(n >> 8);
    if (pad == 0)
      out += char(n);
  }
  return out;
}
Json DbcMeta::json() const {
  Json j;
  j.put("hash", hash);
  j.put("size", size);
  j.put("compressed", compressed);
  return j;
}
static bool validHash(const std::string &s) {
  if (s.size() != 64)
    return false;
  for (char c : s)
    if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
      return false;
  return true;
}
static std::string legacyArchiveName(const DbcMeta &m) {
  return "dbc-" + m.hash + (m.archive.empty() ? "" : "-" + m.archive) + ".gz";
}
static std::string archiveName(const DbcMeta &m) {
  // Full SHA256 encoded as unpadded base64url: 50 chars, below LittleFS's
  // 63-character filename limit. Keep both full hexadecimal hashes in JSON.
  const auto &hash = m.archive.empty() ? m.hash : m.archive;
  if (!validHash(hash)) return legacyArchiveName(m);
  std::string bytes;
  bytes.reserve(32);
  auto nibble = [](char c) { return c <= '9' ? c - '0' : c - 'a' + 10; };
  for (size_t i = 0; i < hash.size(); i += 2)
    bytes += char((nibble(hash[i]) << 4) | nibble(hash[i + 1]));
  auto encoded = base64Encode(bytes);
  for (auto &c : encoded) {
    if (c == '+') c = '-';
    else if (c == '/') c = '_';
  }
  while (!encoded.empty() && encoded.back() == '=') encoded.pop_back();
  return "dbc-" + encoded + ".gz";
}
std::string Storage::dbcPath() const {
  return dbcFile_.empty() ? path(archiveName(dbc_)) : dbcFile_;
}
static std::string hashFile(const std::string &path) {
  std::unique_ptr<FILE, decltype(&fclose)> f(std::fopen(path.c_str(), "rb"),
                                             fclose);
  if (!f)
    fail("Archive inaccessible");
  auto bytes=std::make_unique<std::array<char,4096>>();
  size_t n;
  Sha256 sha;
  while ((n = std::fread(bytes->data(), 1, bytes->size(), f.get())))
    sha.update(bytes->data(), n);
  if (std::ferror(f.get()))
    fail("Erreur lecture archive");
  return sha.finish();
}
static void validateGzip(const std::string &path, const DbcMeta &m) {
  std::unique_ptr<FILE, decltype(&fclose)> f(std::fopen(path.c_str(), "rb"),
                                             fclose);
  if (!f)
    fail("Lecture gzip impossible");
  uint32_t headerCrc = 0;
  size_t consumed = 0;
  auto byte = [&]() {
    int c = std::fgetc(f.get());
    if (c == EOF)
      fail("Gzip tronqué");
    uint8_t b = uint8_t(c);
    headerCrc = uint32_t(mz_crc32(headerCrc, &b, 1));
    if (++consumed > m.compressed)
      fail("En-tête gzip invalide");
    return c;
  };
  if (byte() != 0x1f || byte() != 0x8b || byte() != 8)
    fail("Archive gzip attendue");
  int flags = byte();
  if (flags & 0xe0)
    fail("Drapeaux gzip invalides");
  for (int i = 0; i < 6; i++)
    byte();
  if (flags & 4) {
    int lo = byte(), hi = byte();
    int n = lo | (hi << 8);
    while (n--)
      byte();
  }
  if (flags & 8)
    while (byte() != 0) {
    }
  if (flags & 16)
    while (byte() != 0) {
    }
  if (flags & 2) {
    auto crc = headerCrc;
    int a = byte(), b = byte();
    if ((crc & 0xffff) != unsigned(a | (b << 8)))
      fail("CRC en-tête gzip invalide");
  }
  mz_stream stream{};
  if (mz_inflateInit2(&stream, -15) != MZ_OK)
    fail("Mémoire décompression indisponible");
  struct End {
    mz_stream *s;
    ~End() { mz_inflateEnd(s); }
  } end{&stream};
  // These buffers are live below Storage::commit on a 12 KiB ESP task stack.
  // Keep them on the heap: the former nested frame alone exceeded that budget.
  struct Buffers {std::array<unsigned char,4096> input{},output{};};
  auto buffers=std::make_unique<Buffers>();auto &in=buffers->input;auto &out=buffers->output;
  Sha256 hash;
  uint32_t crc = 0;
  size_t total = 0;
  bool bo = false, sg = false;
  std::string carry;
  for (;;) {
    if (!stream.avail_in) {
      size_t n = std::fread(in.data(), 1, in.size(), f.get());
      if (!n)
        fail("Gzip incomplet");
      stream.next_in = in.data();
      stream.avail_in = unsigned(n);
    }
    stream.next_out = out.data();
    stream.avail_out = unsigned(out.size());
    auto prior = stream.avail_in;
    int rc = mz_inflate(&stream, MZ_NO_FLUSH);
    size_t n = out.size() - stream.avail_out;
    total += n;
    if (total > m.size || total > MaxDbcSize)
      fail("DBC décompressée trop volumineuse");
    for (size_t i = 0; i < n; i++)
      if (out[i] == 0)
        fail("DBC binaire invalide");
    hash.update(out.data(), n);
    crc = uint32_t(mz_crc32(crc, out.data(), n));
    std::string scan =
        carry + std::string(reinterpret_cast<char *>(out.data()), n);
    bo |= scan.find("BO_ ") != std::string::npos;
    sg |= scan.find("SG_ ") != std::string::npos;
    carry = scan.substr(scan.size() > 4 ? scan.size() - 4 : 0);
    if (rc == MZ_STREAM_END)
      break;
    if (rc != MZ_OK || (!n && prior == stream.avail_in))
      fail("Flux deflate invalide");
  }
  auto trailerByte = [&]() {
    if (stream.avail_in) {
      --stream.avail_in;
      return int(*stream.next_in++);
    }
    int c = std::fgetc(f.get());
    if (c == EOF)
      fail("Pied gzip tronqué");
    return c;
  };
  uint32_t trailerCrc = 0, trailerSize = 0;
  for (int i = 0; i < 4; i++)
    trailerCrc |= uint32_t(trailerByte()) << (i * 8);
  for (int i = 0; i < 4; i++)
    trailerSize |= uint32_t(trailerByte()) << (i * 8);
  if (crc != trailerCrc || total != trailerSize || total != m.size)
    fail("CRC ou taille gzip incorrect");
  if (stream.avail_in || std::fgetc(f.get()) != EOF)
    fail("Données après gzip");
  if (!bo || !sg)
    fail("Aucun message/signal DBC");
  if (hash.finish() != m.hash)
    fail("Hash DBC incorrect");
}
Storage::Storage(std::string dir) : dir_(std::move(dir)) {
  try {
    auto raw = read("dbc.json", 512);
    if (!raw.empty()) {
      Json j(raw);
      requireInt(j, "version", 1, 1);
      DbcMeta m{j.text("hash"), size_t(requireInt(j, "size", 1, MaxDbcSize)),
                size_t(requireInt(j, "compressed", 1, MaxGzipSize)),
                j.text("archive")};
      if (!validHash(m.hash) || (!m.archive.empty() && !validHash(m.archive)))
        fail("Métadonnées DBC invalides");
      auto file = path(archiveName(m));
      FILE *f = std::fopen(file.c_str(), "rb");
      if (!f) {
        file = path(legacyArchiveName(m));
        f = std::fopen(file.c_str(), "rb");
      }
      if (!f)
        fail("Archive DBC absente");
      std::fseek(f, 0, SEEK_END);
      auto size = std::ftell(f);
      std::fclose(f);
      if (size < 0 || size_t(size) != m.compressed)
        fail("Archive DBC tronquée");
      validateGzip(file, m);
      dbc_ = std::move(m);
      dbcFile_ = std::move(file);
    }
  } catch (const std::exception &e) {
    error = e.what();
  }
}
std::string Storage::read(const std::string &name, size_t max) const {
  std::unique_ptr<FILE, decltype(&fclose)> f(
      std::fopen(path(name).c_str(), "rb"), fclose);
  if (!f) {
    if (errno == ENOENT)
      return "";
    fail("Ouverture fichier impossible");
  }
  std::string out;
  auto buffer=std::make_unique<std::array<char,4096>>();auto &b=*buffer;
  size_t n;
  while ((n = std::fread(b.data(), 1, b.size(), f.get()))) {
    if (out.size() + n > max)
      fail("Fichier trop volumineux");
    out.append(b.data(), n);
  }
  if (std::ferror(f.get()))
    fail("Erreur lecture fichier");
  return out;
}
bool Storage::writeAtomic(const std::string &name, const std::string &data) {
  auto tmp = path(name + ".tmp"), dest = path(name);
  FILE *f = std::fopen(tmp.c_str(), "wb");
  if (!f) {
    error = "Écriture stockage impossible";
    return false;
  }
  bool ok = std::fwrite(data.data(), 1, data.size(), f) == data.size();
  if (std::fflush(f) != 0)
    ok = false;
  if (std::fclose(f) != 0)
    ok = false;
  if (ok)
    ok = replaceFile(tmp, dest);
  if (!ok) {
    std::remove(tmp.c_str());
    error = "Sauvegarde atomique impossible";
  } else
    error.clear();
  return ok;
}
void Storage::abort() {
  uploading_ = false;
  offset_ = 0;
  std::remove(path("dbc-upload.tmp").c_str());
}
void Storage::begin(const DbcMeta &m) {
  abort();
  if (!validHash(m.hash) || !m.size || m.size > MaxDbcSize ||
      m.compressed < 18 || m.compressed > MaxGzipSize)
    fail("Métadonnées gzip hors limites");
  FILE *f = std::fopen(path("dbc-upload.tmp").c_str(), "wb");
  if (!f)
    fail("Stockage DBC indisponible");
  if (std::fclose(f) != 0)
    fail("Fermeture fichier impossible");
  upload_ = m;
  uploading_ = true;
}
size_t Storage::chunk(size_t offset, const std::string &data) {
  if (!uploading_ || offset != offset_ || data.empty() || data.size() > 768 ||
      offset_ + data.size() > upload_.compressed)
    fail("Offset ou bloc DBC invalide");
  FILE *f = std::fopen(path("dbc-upload.tmp").c_str(), "ab");
  if (!f)
    fail("Écriture bloc DBC impossible");
  bool ok = std::fwrite(data.data(), 1, data.size(), f) == data.size();
  if (std::fclose(f) != 0)
    ok = false;
  if (!ok) {
    abort();
    fail("Écriture DBC échouée");
  }
  return offset_ += data.size();
}
void Storage::commit() {
  if (!uploading_ || offset_ != upload_.compressed)
    fail("Transfert DBC incomplet");
  std::string staged;
  try {
    const auto previous = dbc_.hash.empty() ? std::string() : dbcPath();
    validateGzip(path("dbc-upload.tmp"), upload_);
    upload_.archive = hashFile(path("dbc-upload.tmp"));
    staged = path(archiveName(upload_));
    if (!replaceFile(path("dbc-upload.tmp"), staged))
      fail("Activation archive DBC impossible");
    auto metadata = upload_.json();
    metadata.put("version", 1);
    metadata.put("archive", upload_.archive);
    if (!writeAtomic("dbc.json", metadata.dump()))
      fail("Sauvegarde métadonnées DBC impossible");
    dbc_ = std::move(upload_);
    dbcFile_ = std::move(staged);
    uploading_ = false;
    offset_ = 0;
    if (!previous.empty() && previous != dbcFile_)
      std::remove(previous.c_str());
    error.clear();
  } catch (...) {
    if (!staged.empty() && staged != dbcPath())
      std::remove(staged.c_str());
    abort();
    throw;
  }
}
std::string Storage::download(size_t offset, size_t length) const {
  if (dbc_.hash.empty() || offset > dbc_.compressed || length == 0 ||
      length > 768)
    fail("Lecture DBC invalide");
  std::unique_ptr<FILE, decltype(&fclose)> f(
      std::fopen(dbcPath().c_str(), "rb"), fclose);
  if (!f || std::fseek(f.get(), long(offset), SEEK_SET) != 0)
    fail("Lecture archive impossible");
  length = std::min(length, dbc_.compressed - offset);
  std::string s(length, '\0');
  if (std::fread(&s[0], 1, length, f.get()) != length)
    fail("Archive DBC tronquée");
  return s;
}
} // namespace canbridge
