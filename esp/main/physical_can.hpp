#pragma once
#include "../core/physical_can.hpp"
#include "bridge.hpp"
#include "esp_attr.h"
#include "esp_twai.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/semphr.h"
#include <atomic>
namespace canbridge {
// Place in internal DRAM: ISR callbacks run during LittleFS flash writes.
class EspCanBackend final : public CanBackend {
  // The legacy SDK needs the project-owned result backport. Generic completion
  // alone is never confirmation; unsupported builds stay listen-only.
#if CONFIG_ESP32C5_REV_MIN_FULL >= 100 || defined(RT3_TWAI_HAS_TX_SUCCESS_RESULT)
  static constexpr bool TxConfirmationSupported = true;
#else
  static constexpr bool TxConfirmationSupported = false;
#endif
  struct Channel {
    EspCanBackend *owner = nullptr;
    uint8_t bus = 0;
    twai_node_handle_t node = nullptr;
    SemaphoreHandle_t done = nullptr;
    bool enabled = false, pending = false;
    twai_frame_t tx{};
    uint8_t bytes[8]{};
    Frame original;
    bool txSuccess = false;
    uint64_t txTimestamp = 0;
    twai_node_status_t status{};
    twai_node_record_t record{};
  };
  std::array<PhysicalCanBus, 2> config_;
  std::array<int, 4> keys_;
  bool listenOnly_, running_ = false;
  std::array<Channel, 2> channels_;
  QueueHandle_t received_ = nullptr;
  std::atomic<uint32_t> dropped_{0}, rejected_{0}, rxErrors_{0};
  uint64_t txErrors_ = 0;
  std::string error_;
  static bool IRAM_ATTR onReceive(twai_node_handle_t,
                                  const twai_rx_done_event_data_t *, void *);
  static bool IRAM_ATTR onTransmit(twai_node_handle_t,
                                   const twai_tx_done_event_data_t *, void *);
  bool check(esp_err_t, const char *);
  void closeNodes();

public:
  EspCanBackend(std::array<PhysicalCanBus, 2>, std::array<int, 4>,
                bool listenOnly);
  ~EspCanBackend();
  bool prepare();
  bool start() override;
  void stop() override;
  bool send(const Frame &) override;
  void poll(uint64_t, std::vector<Frame> &) override;
  bool writable() const override { return running_ && !listenOnly_; }
  std::string name() const override { return "hardware"; }
  std::string error() const override { return error_; }
  Json diagnostics() const override;
};
} // namespace canbridge
