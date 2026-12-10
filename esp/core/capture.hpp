#pragma once
#include "json.hpp"
#include <memory>

namespace canbridge {
constexpr size_t MaxCaptureRaw = 1024 * 1024;
constexpr size_t MaxCaptureGzip = 2 * 1024 * 1024;
constexpr uint64_t CaptureMinute = 60000000;

// Serialized by the Bridge owner, like Storage. No uncompressed flash spool.
class CaptureJournal {
  struct Impl;
  std::unique_ptr<Impl> impl_;

public:
  std::string error;
  CaptureJournal(std::string directory, const std::string &boot,
                 size_t quota = 10 * 1024 * 1024);
  ~CaptureJournal();
  void prepare();
  void append(const std::string &line, uint64_t sequence, uint64_t now);
  void tick(uint64_t now);
  void seal();
  Json next(const std::string &after) const;
  std::string read(const std::string &name, size_t offset, size_t length,
                   bool &eof) const;
  void erase(const std::string &name, const std::string &hash);
};
} // namespace canbridge
