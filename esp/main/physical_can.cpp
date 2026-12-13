#include "physical_can.hpp"
#include "esp_timer.h"
#include "esp_twai_onchip.h"
#include <cstring>
namespace canbridge {
EspCanBackend::EspCanBackend(std::array<PhysicalCanBus, 2> cfg,
                             std::array<int, 4> keys, bool listenOnly)
    : config_(cfg), keys_(keys),
      listenOnly_(listenOnly || !TxConfirmationSupported) {
  for (size_t i = 0; i < channels_.size(); ++i) {
    channels_[i].owner = this;
    channels_[i].bus = uint8_t(i);
  }
}
EspCanBackend::~EspCanBackend() {
  stop();
  for (auto &c : channels_)
    if (c.done)
      vSemaphoreDelete(c.done);
  if (received_)
    vQueueDelete(received_);
}
bool EspCanBackend::check(esp_err_t rc, const char *operation) {
  if (rc == ESP_OK)
    return true;
  error_ = std::string(operation) + ": " + esp_err_to_name(rc);
  return false;
}
void EspCanBackend::closeNodes() {
  running_ = false;
  for (auto &c : channels_) {
    if (c.node) {
      // Disable alone retains pending TX pointers in ESP-IDF. Delete too, so
      // old commands cannot resume when the physical source is reselected.
      if (c.enabled)
        twai_node_disable(c.node);
      twai_node_delete(c.node);
      c.node = nullptr;
    }
    c.enabled = c.pending = false;
    if (c.done)
      xSemaphoreTake(c.done, 0);
  }
  if (received_)
    xQueueReset(received_);
}
void EspCanBackend::stop() { closeNodes(); }
bool EspCanBackend::prepare() {
  if (running_)
    return true;
  error_ = physicalCanConfigError(config_, keys_);
  if (!error_.empty())
    return false;
  if (!received_)
    received_ = xQueueCreate(512, sizeof(Frame));
  if (!received_) {
    error_ = "File RX CAN indisponible";
    return false;
  }
  for (size_t i = 0; i < channels_.size(); ++i) {
    auto &c = channels_[i];
    const auto &cfg = config_[i];
    if (!cfg.enabled() || c.node)
      continue;
    if (!c.done)
      c.done = xSemaphoreCreateBinary();
    if (!c.done) {
      error_ = "Semaphore TX CAN indisponible";
      closeNodes();
      return false;
    }
    twai_onchip_node_config_t node{};
    node.io_cfg.tx = gpio_num_t(cfg.tx);
    node.io_cfg.rx = gpio_num_t(cfg.rx);
    node.io_cfg.quanta_clk_out = gpio_num_t(-1);
    node.io_cfg.bus_off_indicator = gpio_num_t(-1);
    node.bit_timing.bitrate = cfg.bitrate;
    node.tx_queue_depth = 1;
    node.fail_retry_cnt = 0;
    node.flags.enable_listen_only = listenOnly_;
    node.flags.no_receive_rtr = true;
    if (!check(twai_new_node_onchip(&node, &c.node), "Initialisation TWAI")) {
      closeNodes();
      return false;
    }
    // IDF treats id=mask=0 as fully open, overriding no_fd/is_ext. A standard
    // range plus two extended half-ranges avoids that special case entirely.
    twai_range_filter_config_t standard{};
    standard.range_high = 0x7ff;
    standard.no_fd = true;
    if (!check(twai_node_config_range_filter(c.node, 0, &standard),
               "Filtre CAN standard")) {
      closeNodes();
      return false;
    }
    twai_mask_filter_config_t filter{};
    filter.no_fd = true;
    filter.is_ext = true;
    filter.mask = 1u << 28;
    if (!check(twai_node_config_mask_filter(c.node, 0, &filter),
               "Filtre CAN etendu bas")) {
      closeNodes();
      return false;
    }
    filter.id = 1u << 28;
    if (!check(twai_node_config_mask_filter(c.node, 1, &filter),
               "Filtre CAN etendu haut")) {
      closeNodes();
      return false;
    }
    twai_event_callbacks_t callbacks{};
    callbacks.on_rx_done = onReceive;
    callbacks.on_tx_done = onTransmit;
    if (!check(twai_node_register_event_callbacks(c.node, &callbacks, &c),
               "Callbacks TWAI")) {
      closeNodes();
      return false;
    }
  }
  return true;
}
bool EspCanBackend::start() {
  if (running_)
    return true;
  if (!prepare())
    return false;
  for (auto &c : channels_)
    if (c.node) {
      if (!check(twai_node_enable(c.node), "Activation TWAI")) {
        closeNodes();
        return false;
      }
      c.enabled = true;
      twai_node_get_info(c.node, &c.status, &c.record);
    }
  running_ = true;
  error_.clear();
  return true;
}
bool IRAM_ATTR EspCanBackend::onReceive(twai_node_handle_t node,
                                        const twai_rx_done_event_data_t *,
                                        void *ctx) {
  auto &c = *static_cast<Channel *>(ctx);
  auto &self = *c.owner;
  uint8_t bytes[64];
  twai_frame_t incoming{};
  incoming.buffer = bytes;
  incoming.buffer_len = sizeof(bytes);
#if CONFIG_ESP32C5_REV_MIN_FULL < 100
  size_t receivedLength = 0;
  if (twai_node_receive_from_isr(node, &incoming.header, bytes, sizeof(bytes),
                                 &receivedLength) != ESP_OK) {
    ++self.rxErrors_;
    return false;
  }
  if (receivedLength < incoming.header.dlc) {
    ++self.rxErrors_;
    return false;
  }
#else
  if (twai_node_receive_from_isr(node, &incoming) != ESP_OK) {
    ++self.rxErrors_;
    return false;
  }
#endif
  const auto &h = incoming.header;
  if (h.fdf || h.rtr || h.dlc > 8 || h.id > (h.ide ? 0x1fffffffu : 0x7ffu)) {
    ++self.rejected_;
    return false;
  }
  Frame f;
  f.timestamp = uint64_t(esp_timer_get_time());
  f.bus = c.bus;
  f.id = h.id;
  f.extended = h.ide;
  f.dlc = uint8_t(h.dlc);
  for (unsigned i = 0; i < h.dlc; ++i)
    f.data[i] = bytes[i];
  BaseType_t woken = pdFALSE;
  if (xQueueSendFromISR(self.received_, &f, &woken) != pdTRUE)
    ++self.dropped_;
  return woken == pdTRUE;
}
bool IRAM_ATTR EspCanBackend::onTransmit(twai_node_handle_t,
                                         const twai_tx_done_event_data_t *event,
                                         void *ctx) {
  auto &c = *static_cast<Channel *>(ctx);
#if CONFIG_ESP32C5_REV_MIN_FULL < 100 && !defined(RT3_TWAI_HAS_TX_SUCCESS_RESULT)
  (void)event;
  c.txSuccess = false;
#else
  c.txSuccess = event && event->done_tx_frame == &c.tx && event->is_tx_success;
#endif
  c.txTimestamp = uint64_t(esp_timer_get_time());
  BaseType_t woken = pdFALSE;
  xSemaphoreGiveFromISR(c.done, &woken);
  return woken == pdTRUE;
}
bool EspCanBackend::send(const Frame &f) {
  if (!running_ || listenOnly_) {
    error_ = "CAN en ecoute seule ou non initialise";
    return false;
  }
  if (f.bus >= channels_.size() || !channels_[f.bus].enabled) {
    error_ = "Voie CAN physique non configuree";
    return false;
  }
  auto &c = channels_[f.bus];
  if (c.pending) {
    error_ = "Transmission CAN precedente encore indeterminee";
    return false;
  }
  if (f.dlc > 8 || f.id > (f.extended ? 0x1fffffffu : 0x7ffu)) {
    error_ = "Trame CAN physique invalide";
    return false;
  }
  if (!check(twai_node_get_info(c.node, &c.status, &c.record), "Etat TWAI"))
    return false;
  if (c.status.state == TWAI_ERROR_BUS_OFF) {
    error_ = "CAN bus-off : reselectonner le physique pour reinitialiser";
    return false;
  }
  c.tx = {};
  std::memcpy(c.bytes, f.data, f.dlc);
  c.original = f;
  c.tx.header.id = f.id;
  c.tx.header.ide = f.extended;
  c.tx.header.dlc = f.dlc;
  c.tx.buffer = c.bytes;
  c.tx.buffer_len = f.dlc;
  xSemaphoreTake(c.done, 0);
  c.txSuccess = false;
  c.txTimestamp = 0;
  c.pending = true;
  if (!check(twai_node_transmit(c.node, &c.tx, 0), "Emission TWAI")) {
    c.pending = false;
    ++txErrors_;
    return false;
  }
  // The driver retains &c.tx and c.bytes. Timeout never releases/reuses them.
  if (xSemaphoreTake(c.done, pdMS_TO_TICKS(20)) != pdTRUE) {
    error_ = "Emission CAN non confirmee (ne pas renvoyer automatiquement)";
    ++txErrors_;
    return false;
  }
  c.pending = false;
  if (!c.txSuccess) {
    error_ = "Echec emission CAN (sans retransmission automatique)";
    ++txErrors_;
    return false;
  }
  error_.clear();
  return true;
}
void EspCanBackend::poll(uint64_t, std::vector<Frame> &out) {
  if (!running_)
    return;
  for (auto &c : channels_)
    if (c.enabled) {
      if (c.pending && xSemaphoreTake(c.done, 0) == pdTRUE) {
        c.pending = false;
        if (c.txSuccess) {
          auto f = c.original;
          f.tx = true;
          f.timestamp = c.txTimestamp;
          out.push_back(f);
        }
      }
      twai_node_get_info(c.node, &c.status, &c.record);
      if (c.status.state == TWAI_ERROR_BUS_OFF)
        error_ = "CAN bus-off : reselectonner le physique pour reinitialiser";
    }
  Frame frame;
  for (unsigned n = 0; n < 128 && xQueueReceive(received_, &frame, 0) == pdTRUE;
       ++n)
    out.push_back(frame);
}
Json EspCanBackend::diagnostics() const {
  Json result, buses("[]");
  result.put("listen_only", listenOnly_);
  result.put("running", running_);
  result.put("tx_confirmation_supported", TxConfirmationSupported);
  result.put("rx_queue_capacity", 512);
  result.put("rx_dropped", std::to_string(dropped_.load()));
  result.put("rx_rejected", std::to_string(rejected_.load()));
  result.put("rx_errors", std::to_string(rxErrors_.load()));
  result.put("tx_errors", std::to_string(txErrors_));
  const char *states[] = {"active", "warning", "passive", "bus_off"};
  for (size_t i = 0; i < channels_.size(); ++i) {
    const auto &c = channels_[i];
    Json bus;
    bus.put("bus", i == 0 ? "Confort" : "Chargeur CD");
    bus.put("configured", config_[i].enabled());
    bus.put("tx_gpio", config_[i].tx);
    bus.put("rx_gpio", config_[i].rx);
    bus.put("bitrate", int(config_[i].bitrate));
    bus.put("enabled", c.enabled);
    bus.put("state",
            c.enabled ? states[unsigned(c.status.state) % 4] : "stopped");
    bus.put("tx_pending", c.pending);
    bus.put("tx_error_count", int(c.status.tx_error_count));
    bus.put("rx_error_count", int(c.status.rx_error_count));
    bus.put("bus_errors", std::to_string(c.record.bus_err_num));
    cJSON_AddItemToArray(buses.raw(), cJSON_Duplicate(bus.raw(), 1));
  }
  result.put("buses", buses);
  return result;
}
} // namespace canbridge
