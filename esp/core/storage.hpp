#pragma once
#include "json.hpp"
#include <cstdio>
namespace canbridge {
constexpr size_t MaxDbcSize = 2 * 1024 * 1024, MaxGzipSize = 1024 * 1024;
std::string base64Encode(const std::string &);
std::string base64Decode(const std::string &);
struct DbcMeta {
  std::string hash;
  size_t size = 0, compressed = 0;
  std::string archive; // Internal compressed-content address, not on the wire.
  DbcMeta(std::string h = "", size_t s = 0, size_t c = 0, std::string a = "")
      : hash(std::move(h)), size(s), compressed(c), archive(std::move(a)) {}
  Json json() const;
};
class Storage {
  std::string dir_, dbcFile_;
  DbcMeta dbc_, upload_;
  size_t offset_ = 0;
  bool uploading_ = false;

public:
  std::string error;
  explicit Storage(std::string dir);
  std::string path(const std::string &name) const { return dir_ + "/" + name; }
  std::string read(const std::string &name, size_t max) const;
  bool writeAtomic(const std::string &name, const std::string &bytes);
  DbcMeta dbc() const { return dbc_; }
  std::string dbcPath() const;
  void begin(const DbcMeta &);
  size_t chunk(size_t offset, const std::string &bytes);
  void commit();
  void abort();
  std::string download(size_t offset, size_t length) const;
};
} // namespace canbridge
