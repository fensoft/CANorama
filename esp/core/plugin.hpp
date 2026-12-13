#pragma once
#include "frame.hpp"
#include "storage.hpp"
#include <functional>
#include <map>
#include <memory>
#include <deque>
#include <vector>

namespace canbridge {
constexpr size_t MaxPluginBytes = 32768;

// Raw CAN scheduler. No vehicle-specific field or behavior belongs here.
class EspPlugin {
  struct Input {
    Frame identity, latest;
    uint64_t maxAge = 0;
    bool seen = false;
  };
  struct Condition {
    enum Kind { Always, Leaf, All, Any } kind = Always;
    size_t input = 0;
    int byte = 0, mask = 0, eq = 0;
    std::vector<Condition> children;
  };
  struct Emission {
    std::string key;
    Frame frame;
    Condition when;
    uint64_t period = 0, next = 0;
    bool eligible = false;
  };
  struct Program {
    std::string name;
    std::vector<Input> inputs;
    Condition when;
    std::vector<Emission> emissions;
  };
  Storage &storage_;
  std::string file_;
  Program program_;
  std::string raw_, hash_, backend_, error_;
  bool enabled_ = false, suspended_ = false, fault_ = false;
  uint64_t sent_ = 0;
  struct LogEntry { uint64_t seq, timestamp; std::string event, message; };
  std::deque<LogEntry> log_;
  uint64_t logSeq_ = 0, now_ = 0;
  void log(const char *, const std::string &) noexcept;
  Json logPage(const Json &) const;
  std::string upload_, uploadHash_;
  size_t uploadSize_ = 0;
  bool uploading_ = false;
  static Program compile(const std::string &);
  static bool evaluate(const Condition &, const Program &, uint64_t);
  void save(const std::string &, bool, const std::string &, const std::string & = "");
  void suspend(const std::string &);
  void resetRuntime();

public:
  explicit EspPlugin(Storage &, std::string file = "esp-plugin.json");
  void receive(const Frame &, uint64_t);
  void backendChanged(const std::string &);
  void tick(uint64_t, const std::string &, bool,
            const std::function<void(const Frame &)> &);
  void abortUpload();
  void stopForError(const std::string &message) { suspend(message); resetRuntime(); }
  Json info() const;
  Json command(const std::string &, const Json &, const std::string &, bool, uint64_t = 0);
  void recordError(const std::string &message) noexcept { log("error",message); }
};

// Collection ownership is separate from the generic per-document scheduler.
class EspPlugins {
  Storage &storage_;
  std::vector<std::string> ids_;
  std::map<std::string, std::unique_ptr<EspPlugin>> entries_;
  std::unique_ptr<EspPlugin> staged_;
  std::string uploadId_, error_;
  size_t uploadSize_ = 0;
  bool removalIndexDirty_ = false;
  uint64_t now_ = 0;
  static std::string file(const std::string &);
  void manifest(const std::vector<std::string> &);
public:
  explicit EspPlugins(Storage &);
  void receive(const Frame &, uint64_t);
  void backendChanged(const std::string &);
  void tick(uint64_t, const std::string &, bool, const std::function<void(const Frame &)> &);
  void abortUpload();
  Json info() const; // Legacy default entry, for older clients.
  size_t size() const { return ids_.size(); }
  std::string error() const { return error_; }
  Json command(const std::string &, const Json &, const std::string &, bool);
};
}
