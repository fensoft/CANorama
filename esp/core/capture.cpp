#include "capture.hpp"
#include "miniz.h"
#include "sha256.hpp"
#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <dirent.h>
#include <sys/stat.h>

namespace canbridge {
namespace {
bool validName(const std::string &s) {
  if (s.size() != 62 || s.substr(0, 4) != "can-" || s[36] != '-' ||
      s.substr(53) != ".jsonl.gz")
    return false;
  for (size_t i = 4; i < 53; ++i) {
    if (i == 36)
      continue;
    if (!((s[i] >= '0' && s[i] <= '9') || (s[i] >= 'a' && s[i] <= 'f')))
      return false;
  }
  return true;
}
void requireName(const std::string &s) {
  if (!validName(s))
    throw std::runtime_error("Nom de capture invalide");
}
size_t fileSize(const std::string &path) {
  struct stat st {};
  if (stat(path.c_str(), &st) || st.st_size < 0 || !S_ISREG(st.st_mode))
    throw std::runtime_error("Capture indisponible");
  return size_t(st.st_size);
}
template <class F> void visit(const std::string &dir, F accept) {
  std::unique_ptr<DIR, decltype(&closedir)> d(opendir(dir.c_str()), closedir);
  if (!d)
    throw std::runtime_error("Stockage des captures indisponible");
  errno = 0;
  while (auto e = readdir(d.get())) {
    accept(std::string(e->d_name));
    errno = 0;
  }
  if (errno)
    throw std::runtime_error("Lecture dossier captures impossible");
}
std::string hashFile(const std::string &path) {
  FILE *f = std::fopen(path.c_str(), "rb");
  if (!f)
    throw std::runtime_error("Lecture capture impossible");
  Sha256 sha;
  char buf[4096];
  size_t n;
  while ((n = std::fread(buf, 1, sizeof(buf), f)))
    sha.update(buf, n);
  bool failed = std::ferror(f);
  std::fclose(f);
  if (failed)
    throw std::runtime_error("Lecture capture interrompue");
  return sha.finish();
}
} // namespace
struct CaptureJournal::Impl {
  std::string dir, prefix, name, temporary;
  size_t quota, stored = 0, compressed = 0, raw = 0;
  uint64_t window = 0;
  uint32_t crc = 0;
  FILE *file = nullptr;
  bool prepared = false;
  std::unique_ptr<tdefl_compressor> compressor;
  // stdio batches small writes; miniz normally outputs complete large blocks.
  char io[16384];
  Impl(std::string d, const std::string &boot, size_t q)
      : dir(std::move(d)), prefix("can-" + sha256(boot).substr(0, 32) + "-"),
        quota(q) {}
  ~Impl() { abort(); }
  void abort() {
    if (file) {
      std::fclose(file);
      file = nullptr;
    }
    if (!temporary.empty())
      std::remove(temporary.c_str());
    temporary.clear();
    name.clear();
    raw = compressed = 0;
  }
  bool write(const void *p, size_t n) {
    if (stored > quota || compressed > quota - stored ||
        n > quota - stored - compressed)
      return false;
    if (std::fwrite(p, 1, n, file) != n)
      return false;
    compressed += n;
    return true;
  }
  static mz_bool output(const void *p, int n, void *user) {
    return static_cast<Impl *>(user)->write(p, size_t(n)) ? MZ_TRUE : MZ_FALSE;
  }
};
CaptureJournal::CaptureJournal(std::string dir, const std::string &boot,
                               size_t quota)
    : impl_(new Impl(std::move(dir), boot, quota)) {}
CaptureJournal::~CaptureJournal() = default;
void CaptureJournal::prepare() {
  auto &s = *impl_;
  if (s.prepared)
    return;
  if (!s.compressor)
    s.compressor.reset(new tdefl_compressor);
  // Only unfinished capture files can be discarded after power loss.
  visit(s.dir, [&](const std::string &name) {
    if (name.size() > 5 && name.substr(name.size() - 5) == ".part" &&
        validName(name.substr(0, name.size() - 5) + ".jsonl.gz"))
      if (std::remove((s.dir + "/" + name).c_str()))
        throw std::runtime_error("Nettoyage capture interrompue impossible");
  });
  s.prepared = true;
}
void CaptureJournal::append(const std::string &line, uint64_t seq,
                            uint64_t now) {
  if (!error.empty())
    return; // An explicit successful deletion can free space.
  auto &s = *impl_;
  try {
    tick(now);
    if (!error.empty())
      return;
    if (s.file && s.raw + line.size() > MaxCaptureRaw)
      seal();
    if (!error.empty())
      return;
    if (!s.file) {
      prepare();
      s.stored = 0;
      visit(s.dir, [&](const std::string &name) {
        if (validName(name))
          s.stored += fileSize(s.dir + "/" + name);
      });
      if (s.stored >= s.quota)
        throw std::runtime_error("Quota captures plein");
      char suffix[32];
      std::snprintf(suffix, sizeof(suffix), "%016llx.jsonl.gz",
                    static_cast<unsigned long long>(seq));
      s.name = s.prefix + suffix;
      // Existing LittleFS images have name_max=64. Final: 62, temporary: 58.
      s.temporary = s.dir + "/" + s.name.substr(0, s.name.size() - 9) + ".part";
      struct stat st {};
      if (!stat((s.dir + "/" + s.name).c_str(), &st))
        throw std::runtime_error("Capture deja existante");
      s.file = std::fopen(s.temporary.c_str(), "wb");
      if (!s.file)
        throw std::runtime_error("Creation capture impossible");
      std::setvbuf(s.file, s.io, _IOFBF, sizeof(s.io));
      s.raw = s.compressed = s.crc = 0;
      s.window = now / CaptureMinute;
      const unsigned char header[] = {0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 255};
      if (!s.write(header, sizeof(header)) ||
          tdefl_init(s.compressor.get(), Impl::output, &s,
                     32 | TDEFL_GREEDY_PARSING_FLAG) != TDEFL_STATUS_OKAY)
        throw std::runtime_error(
            "Initialisation gzip impossible / quota plein");
    }
    s.crc = uint32_t(
        mz_crc32(s.crc, reinterpret_cast<const unsigned char *>(line.data()),
                 line.size()));
    s.raw += line.size();
    if (tdefl_compress_buffer(s.compressor.get(), line.data(), line.size(),
                              TDEFL_NO_FLUSH) != TDEFL_STATUS_OKAY)
      throw std::runtime_error("Ecriture gzip impossible / quota plein");
  } catch (const std::exception &e) {
    error = e.what();
    s.abort();
  }
}
void CaptureJournal::tick(uint64_t now) {
  if (impl_->file && now / CaptureMinute != impl_->window)
    seal();
}
void CaptureJournal::seal() {
  auto &s = *impl_;
  if (!s.file)
    return;
  try {
    if (tdefl_compress_buffer(s.compressor.get(), nullptr, 0, TDEFL_FINISH) !=
        TDEFL_STATUS_DONE)
      throw std::runtime_error("Finalisation gzip impossible / quota plein");
    unsigned char trailer[8];
    for (unsigned i = 0; i < 4; ++i) {
      trailer[i] = uint8_t(s.crc >> (8 * i));
      trailer[4 + i] = uint8_t(s.raw >> (8 * i));
    }
    bool ok = s.write(trailer, sizeof(trailer));
    if (std::fflush(s.file))
      ok = false;
    if (std::fclose(s.file))
      ok = false;
    s.file = nullptr;
    if (!ok || std::rename(s.temporary.c_str(), (s.dir + "/" + s.name).c_str()))
      throw std::runtime_error("Sauvegarde gzip impossible / quota plein");
    s.temporary.clear();
    s.name.clear();
    s.raw = s.compressed = 0;
  } catch (const std::exception &e) {
    error = e.what();
    s.abort();
  }
}
Json CaptureJournal::next(const std::string &after) const {
  if (!after.empty())
    requireName(after);
  Json r;
  r.put("eof", true);
  std::string candidate;
  visit(impl_->dir, [&](const std::string &name) {
    if (validName(name) && name > after &&
        (candidate.empty() || name < candidate))
      candidate = name;
  });
  if (!candidate.empty()) {
    const auto &name = candidate;
    const auto path = impl_->dir + "/" + name;
    const auto size = fileSize(path);
    if (size > MaxCaptureGzip)
      throw std::runtime_error("Capture trop volumineuse");
    r.put("eof", false);
    r.put("name", name);
    r.put("compressed", size);
    r.put("sha256", hashFile(path));
  }
  return r;
}
std::string CaptureJournal::read(const std::string &name, size_t off,
                                 size_t len, bool &eof) const {
  requireName(name);
  const auto path = impl_->dir + "/" + name;
  const auto size = fileSize(path);
  if (size > MaxCaptureGzip || off > size || !len || len > 768)
    throw std::runtime_error("Bloc capture invalide");
  FILE *f = std::fopen(path.c_str(), "rb");
  if (!f)
    throw std::runtime_error("Lecture capture impossible");
  std::string data(std::min(len, size - off), '\0');
  bool ok =
      !std::fseek(f, long(off), SEEK_SET) &&
      (data.empty() || std::fread(&data[0], 1, data.size(), f) == data.size());
  std::fclose(f);
  if (!ok)
    throw std::runtime_error("Lecture capture interrompue");
  eof = off + data.size() == size;
  return data;
}
void CaptureJournal::erase(const std::string &name, const std::string &hash) {
  requireName(name);
  const auto path = impl_->dir + "/" + name;
  if (hash != hashFile(path))
    throw std::runtime_error("Empreinte capture differente");
  if (std::remove(path.c_str()))
    throw std::runtime_error("Suppression capture impossible");
  error.clear();
}
} // namespace canbridge
