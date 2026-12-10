#pragma once
#include "capture.hpp"
#include "storage.hpp"
#include <array>
#include <functional>
#include <map>
#include <vector>
namespace canbridge {
struct Frame {
  uint64_t seq = 0, timestamp = 0;
  uint32_t id = 0;
  uint8_t data[8]{};
  uint8_t dlc = 0, bus = 0;
  bool extended = false, tx = false;
};
static_assert(sizeof(Frame) <= 40, "Keep raw ring records compact");
inline bool keyPinsAllowed(const std::array<int, 4> &pins) {
  // ESP32-C5 board policy: reserve MSPI15..22, USB13/14, boot27/28, CAN4/5.
  for (size_t i = 0; i < pins.size(); i++) {
    int p = pins[i];
    if (p < 0 || p > 26 || p == 4 || p == 5 || p == 13 || p == 14 ||
        (p >= 15 && p <= 22))
      return false;
    for (size_t j = 0; j < i; j++)
      if (pins[j] == p)
        return false;
  }
  return true;
}
Frame parseFrame(const Json &);
Json frameJson(const Frame &, const std::string &boot, bool historical = false);
class CanBackend {
public:
  virtual ~CanBackend() = default;
  virtual bool start() = 0;
  virtual void stop() = 0;
  virtual bool send(const Frame &) = 0;
  virtual std::string name() const = 0;
  virtual void poll(uint64_t, std::vector<Frame> &) = 0;
  virtual bool writable() const { return true; }
  virtual std::string error() const { return ""; }
  virtual Json diagnostics() const { return Json(); }
};
struct SignalRange {
  std::vector<uint8_t> bits;
  uint64_t min = 0, max = 0, bias = 0;
  bool discrete = false, started = false;
  int holdMin = 1, holdMax = 1, remaining = 0;
  uint64_t current = 0;
  std::vector<uint64_t> values;
};
struct SimulatedDefinition {
  Frame frame;
  std::vector<SignalRange> signals;
};
class SimulatedCanBackend final : public CanBackend {
  uint32_t random_ = 0x1234abcd;
  uint64_t next_ = 0;
  uint32_t random();
  uint64_t between(uint64_t, uint64_t);

public:
  SimulatedCanBackend();
  bool enabled = false;
  int period_ms = 1000, drift_percent = 5;
  uint64_t sent = 0;
  std::vector<SimulatedDefinition> definitions;
  void reset() {
    sent = 0;
    next_ = 0;
  }
  bool start() override { return true; }
  void stop() override { enabled = false; }
  bool send(const Frame &) override { return true; }
  std::string name() const override { return "simulated"; }
  void poll(uint64_t, std::vector<Frame> &) override;
};
struct Session {
  bool connected = false, ready = false;
  uint64_t sent = 0, acknowledged = 0, replayEnd = 0;
};
class LineFramer {
  std::string partial_;
  bool discard_ = false;
  size_t dropped_ = 0;

public:
  std::vector<std::string> feed(const std::string &bytes);
  size_t dropped() const { return dropped_; }
};
struct HttpResponse {
  int status = 200;
  std::string type = "application/json; charset=utf-8", body, file;
  std::map<std::string, std::string> headers;
};
class Bridge {
  Storage storage_;
  CaptureJournal captures_;
  bool autonomousCapture_ = false, usbHost_ = false;
  std::string boot_;
  Frame *ring_ = nullptr;
  size_t capacity_ = 0, count_ = 0;
  uint64_t latest_ = 0, now_ = 0;
  SimulatedCanBackend simulated_;
  CanBackend *hardware_ = nullptr;
  CanBackend *backend_ = &simulated_;
  bool backendStarted_ = true;
  bool captureEligible() const {
    return autonomousCapture_ && !usbHost_ && hardware_ &&
           backend_ == hardware_ && backendStarted_;
  }
  std::string backendRunError_;
  bool selectBackend(CanBackend &);
  std::string presets_ = "[]";
  int keys_ = 0;
  bool keysPulseActive_ = false, keysReleasePending_ = false;
  uint64_t keysPulseUntil_ = 0;
  std::string keysError_;
  std::function<bool(uint8_t)> gpio_;
  using RandomSignal = SignalRange;
  struct ReplaySignal {
    uint64_t mask = 0, contextMask = 0;
    int index = -1;
    bool paused = false;
    std::vector<RandomSignal> ranges;
  };
  struct PeriodicReplay {
    Frame frame;
    int periodMs = 1000;
    uint64_t next = 0, contextMask = 0;
    std::string dbcHash;
    std::vector<ReplaySignal> signals;
  };
  std::vector<PeriodicReplay> periodicReplays_;
  bool restoringReplays_ = false;
  bool saveLibraryState(const Json &, const std::vector<PeriodicReplay> &);
  void restoreReplays(const Json &);
  uint64_t randomState_ = 0x9e3779b97f4a7c15ULL;
  uint64_t randomBetween(uint64_t min, uint64_t max);
  std::vector<RandomSignal> parseRanges(const Json &, const Frame &) const;
  Json hello(const char *type = "hello") const;
  Frame &at(uint64_t seq) { return ring_[(seq - 1) % capacity_]; }
  const Frame &at(uint64_t seq) const { return ring_[(seq - 1) % capacity_]; }
  uint64_t send(Frame);
  void setKeys(int);
  void releaseKeys();

public:
  explicit Bridge(std::string storageDirectory, std::string bootId);
  void initRing(Frame *memory, size_t capacity);
  size_t capacity() const { return capacity_; }
  uint64_t oldest() const {
    return count_ ? latest_ - count_ + 1 : latest_ + 1;
  }
  void setGpio(std::function<bool(uint8_t)> f) { gpio_ = std::move(f); }
  void tick(uint64_t now);
  void receive(Frame);
  bool setHardwareBackend(CanBackend &);
  void enableAutonomousCapture();
  void setUsbHost(bool connected);
  Json status() const;
  std::string command(Session &, const std::string &);
  std::vector<std::string> poll(Session &, size_t limit = 16);
  void disconnect(Session &);
  HttpResponse http(const std::string &method, const std::string &url,
                    const std::string &body = "",
                    const std::map<std::string, std::string> &headers = {});
};
} // namespace canbridge
