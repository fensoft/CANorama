#pragma once
#include <cstdint>
#include <string>

namespace canbridge {
// USB-only, independent of Bridge initialization. At most one local line is
// retained when the nonblocking USB writer is full; no catch-up emissions.
class UsbPresenceBeacon {
public:
  explicit UsbPresenceBeacon(int resetReason = 0) : resetReason_(resetReason) {}
  void tick(uint64_t uptimeMs, bool host, bool session, bool ready,
            bool outputIdle = true) {
    if (session) {
      eligible_ = false;
      beforeHello();
      return;
    }
    const bool first = !eligible_;
    eligible_ = true;
    if (!outputIdle || !line_.empty() ||
        (!first && emitted_ && uptimeMs - last_ < 2000))
      return;
    line_ = "{\"type\":\"usb_beacon\",\"version\":1,\"uptime_ms\":\"" +
            std::to_string(uptimeMs) + "\",\"phase\":\"" +
            (ready ? "ready" : "starting") + "\",\"host_detected\":" +
            (host ? "true" : "false") + ",\"reset_reason\":" +
            std::to_string(resetReason_) + "}\n";
    last_ = uptimeMs;
    emitted_ = true;
  }
  const std::string &pending() const { return line_; }
  void consume(size_t bytes) {
    if (bytes == 0) return;
    line_.erase(0, bytes);
    partial_ = !line_.empty();
  }
  // A hello can replace unsent diagnostics, but cannot truncate a line whose
  // prefix has already entered the driver. Drain that suffix before replies.
  void beforeHello() { if (!partial_) line_.clear(); }
private:
  std::string line_;
  int resetReason_ = 0;
  uint64_t last_ = 0;
  bool emitted_ = false, eligible_ = false, partial_ = false;
};
}
