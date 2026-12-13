#include "bridge.hpp"
#include "driver/gpio.h"
#include "driver/usb_serial_jtag.h"
#include "esp_event.h"
#include "esp_app_desc.h"
#include "esp_chip_info.h"
#include "esp_flash.h"
#include "esp_flash_encrypt.h"
#include "esp_mac.h"
#include "esp_ota_ops.h"
#include "esp_secure_boot.h"
#include "sha256.hpp"
#include "esp_heap_caps.h"
#include "esp_http_server.h"
#include "esp_littlefs.h"
#include "esp_log.h"
#include "esp_netif.h"
#include "esp_psram.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "esp_system.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "nvs_flash.h"
#include "physical_can.hpp"
#include "usb_presence_beacon.hpp"
#include "panic_snapshot.hpp"
#include "soc/uart_pins.h"
#include <algorithm>
#include <atomic>
#include <cstring>
#include <memory>
using namespace canbridge;
namespace {
const char *Tag = "can-bridge";
Json firmwareIdentity() {
  Json info;
  esp_chip_info_t chip{};
  esp_chip_info(&chip);
  uint32_t flashBytes = 0;
  ESP_ERROR_CHECK(esp_flash_get_size(nullptr, &flashBytes));
  const auto *partition = esp_ota_get_running_partition();
  const auto *app = esp_app_get_description();
  info.put("chip_family", "esp32c5");
  info.put("reset_reason", int(esp_reset_reason()));
  PanicSnapshot crash;
  if (readPanicSnapshot(crash)) {
    Json p;
    p.put("pc", size_t(crash.pc));p.put("exception", size_t(crash.exception));
    p.put("cause", size_t(crash.cause));p.put("badaddr", size_t(crash.badaddr));
    p.put("ra", size_t(crash.ra));p.put("sp", size_t(crash.sp));p.put("fp", size_t(crash.fp));
    p.put("reason_address", size_t(crash.reason));p.put("description_address", size_t(crash.description));
    info.put("last_panic", p);
  }
  info.put("revision", int(chip.revision));
  info.put("flash_bytes", size_t(flashBytes));
  info.put("app_offset", size_t(partition->address));
  info.put("app_partition_size", size_t(partition->size));
  info.put("recovery_loader", CONFIG_PARTITION_TABLE_OFFSET == 0x10000 ? 1 : 0);
  info.put("version", app->version);
  char elf[65];
  for (size_t i = 0; i < 32; ++i)
    snprintf(elf + i * 2, 3, "%02x", app->app_elf_sha256[i]);
  info.put("app_elf_sha256", elf);
  std::array<uint8_t, 0x1000> table;
  ESP_ERROR_CHECK(esp_flash_read(nullptr, table.data(), CONFIG_PARTITION_TABLE_OFFSET, table.size()));
  Sha256 digest;
  digest.update(table.data(), table.size());
  info.put("partition_table_sha256", digest.finish());
  info.put("secure_boot", esp_secure_boot_enabled());
  info.put("flash_encryption", esp_flash_encryption_enabled());
  uint8_t mac[6];
  ESP_ERROR_CHECK(esp_read_mac(mac, ESP_MAC_BASE));
  char device[18];
  snprintf(device, sizeof(device), "%02x:%02x:%02x:%02x:%02x:%02x", mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
  info.put("device_id", device);
  return info;
}
std::unique_ptr<Bridge> engine;
SemaphoreHandle_t mutex;
std::atomic<bool> ready{false};
bool filesystemReady = false;
size_t initialFreeSpiram = 0, ringBytes = 0;
const int keyPins[4] = {CONFIG_CAN_KEY_GPIO0, CONFIG_CAN_KEY_GPIO1,
                        CONFIG_CAN_KEY_GPIO2, CONFIG_CAN_KEY_GPIO3};
bool pinsReady = false;
const std::array<PhysicalCanBus, 2> canBuses{
    {{CONFIG_CAN_CONFORT_TX_GPIO, CONFIG_CAN_CONFORT_RX_GPIO,
      CONFIG_CAN_CONFORT_BITRATE},
     {CONFIG_CAN_CD_TX_GPIO, CONFIG_CAN_CD_RX_GPIO, CONFIG_CAN_CD_BITRATE}}};
const std::array<int, 4> configuredKeys{
    {CONFIG_CAN_KEY_GPIO0, CONFIG_CAN_KEY_GPIO1, CONFIG_CAN_KEY_GPIO2,
     CONFIG_CAN_KEY_GPIO3}};
#ifdef CONFIG_CAN_LISTEN_ONLY
constexpr bool ListenOnly = true;
#else
constexpr bool ListenOnly = false;
#endif
DRAM_ATTR EspCanBackend physical(canBuses, configuredKeys, ListenOnly);
struct Lock {
  Lock() { xSemaphoreTake(mutex, portMAX_DELAY); }
  ~Lock() { xSemaphoreGive(mutex); }
};
void setupPins() {
  if (!keyPinsAllowed({keyPins[0], keyPins[1], keyPins[2], keyPins[3]}))
    return;
  for (int i = 0; i < 4; i++) {
    int pin = keyPins[i];
    if (pin < 0 || !GPIO_IS_VALID_OUTPUT_GPIO(pin) || pin == 13 || pin == 14 ||
        pin == 27 || pin == 28 || pin == U0TXD_GPIO_NUM ||
        pin == U0RXD_GPIO_NUM)
      return;
    for (int j = 0; j < i; j++)
      if (keyPins[j] == pin)
        return;
  }
  // Board-specific flash/PSRAM/strap assignments must also be checked in
  // menuconfig.
  gpio_config_t c{};
  for (int pin : keyPins)
    c.pin_bit_mask |= 1ULL << pin;
  c.mode = GPIO_MODE_OUTPUT;
  c.pull_up_en = GPIO_PULLUP_DISABLE;
  c.pull_down_en = GPIO_PULLDOWN_ENABLE;
  c.intr_type = GPIO_INTR_DISABLE;
  for (int pin : keyPins)
    gpio_set_level(gpio_num_t(pin), 0);
  if (gpio_config(&c) == ESP_OK)
    pinsReady = true;
}
bool outputKeys(uint8_t mask) {
  if (!pinsReady)
    return mask == 0;
  for (int i = 0; i < 4; i++)
    if (gpio_set_level(gpio_num_t(keyPins[i]), (mask >> i) & 1) != ESP_OK)
      return false;
  return true;
}
void usbTask(void *) {
  Session session;
  LineFramer lines;
  std::string pending;
  UsbPresenceBeacon beacon{int(esp_reset_reason())};
  uint64_t lastInput = 0;
  for (;;) {
    const bool initialized = ready.load();
    beacon.tick(uint64_t(esp_timer_get_time()) / 1000,
                usb_serial_jtag_is_connected(), session.connected, initialized,
                pending.empty());
    if (!beacon.pending().empty()) {
      int written = usb_serial_jtag_write_bytes(
          beacon.pending().data(), beacon.pending().size(), 0);
      if (written > 0) beacon.consume(size_t(written));
    }
    // Network startup/ring initialization may still be running. Do not touch
    // the engine or consume the client's hello until its state is published.
    if (!initialized) {
      vTaskDelay(pdMS_TO_TICKS(10));
      continue;
    }
    char in[512];
    int n = usb_serial_jtag_read_bytes(in, sizeof(in), pdMS_TO_TICKS(5));
    if (n > 0) {
      lastInput = uint64_t(esp_timer_get_time());
      for (auto &line : lines.feed(std::string(in, size_t(n)))) {
        bool newHello = false;
        try {
          Json message(line);
          newHello = message.text("type") == "hello";
          if (message.text("type") == "recovery_enter" && session.connected &&
              CONFIG_PARTITION_TABLE_OFFSET == 0x10000) {
            // USB-only explicit maintenance request. Reboot enters the permanent
            // loader before any CAN/DBC/plugin task can run again.
            const char response[] = "\n{\"type\":\"ack\",\"rid\":\"recovery\",\"state\":\"rebooting\"}\n";
            usb_serial_jtag_write_bytes(response, sizeof(response)-1, pdMS_TO_TICKS(200));
            usb_serial_jtag_wait_tx_done(pdMS_TO_TICKS(200));
            esp_restart();
          }
        } catch (...) {
        }
        std::string answer;
        {
          Lock lock;
          if (newHello) {
            engine->disconnect(session);
            pending.clear();
            beacon.beforeHello();
          }
          answer = engine->command(session, line);
        }
        if (!answer.empty())
          pending += answer + "\n";
      }
    }
    auto now = uint64_t(esp_timer_get_time());
    if (session.connected &&
        (!usb_serial_jtag_is_connected() || now - lastInput > 15000000)) {
      Lock lock;
      engine->disconnect(session);
      pending.clear();
      lines = LineFramer{};
    }
    if (pending.size() < 4096) {
      std::vector<std::string> events;
      {
        Lock lock;
        events = engine->poll(session, 8);
      }
      for (auto &line : events)
        pending += line + "\n";
    }
    if (beacon.pending().empty() && !pending.empty()) {
      int written = usb_serial_jtag_write_bytes(
          pending.data(), std::min(pending.size(), size_t(1024)), 0);
      if (written > 0)
        pending.erase(0, size_t(written));
    }
    if (pending.size() > 32768) {
      Lock lock;
      engine->disconnect(session);
      pending.clear();
    }
    vTaskDelay(pdMS_TO_TICKS(1));
  }
}
extern const unsigned char webIndex[] asm("_binary_index_html_start");
extern const unsigned char webIndexEnd[] asm("_binary_index_html_end");
extern const unsigned char webStyle[] asm("_binary_style_css_start");
extern const unsigned char webStyleEnd[] asm("_binary_style_css_end");
extern const unsigned char webApp[] asm("_binary_app_js_start");
extern const unsigned char webAppEnd[] asm("_binary_app_js_end");
extern const unsigned char webDbc[] asm("_binary_dbc_js_start");
extern const unsigned char webDbcEnd[] asm("_binary_dbc_js_end");
extern const unsigned char webI18n[] asm("_binary_i18n_js_start");
extern const unsigned char webI18nEnd[] asm("_binary_i18n_js_end");
esp_err_t webHandler(httpd_req_t *req) {
  if (!ready.load()) {
    httpd_resp_set_status(req, "503 Service Unavailable");
    return httpd_resp_sendstr(req, "Initialisation du tampon CAN");
  }
  std::string method = req->method == HTTP_GET ? "GET" : "POST", url = req->uri,
              path = url.substr(0, url.find('?'));
  if (method == "GET") {
    const unsigned char *start = nullptr, *end = nullptr;
    const char *type = nullptr;
    if (path == "/" || path == "/index.html") {
      start = webIndex;
      end = webIndexEnd;
      type = "text/html; charset=utf-8";
    } else if (path == "/style.css") {
      start = webStyle;
      end = webStyleEnd;
      type = "text/css; charset=utf-8";
    } else if (path == "/app.js") {
      start = webApp;
      end = webAppEnd;
      type = "text/javascript; charset=utf-8";
    } else if (path == "/i18n.js") {
      start = webI18n;
      end = webI18nEnd;
      type = "text/javascript; charset=utf-8";
    } else if (path == "/dbc.js") {
      start = webDbc;
      end = webDbcEnd;
      type = "text/javascript; charset=utf-8";
    }
    if (start) {
      httpd_resp_set_type(req, type);
      httpd_resp_set_hdr(req, "Cache-Control", "no-cache");
      return httpd_resp_send(req, reinterpret_cast<const char *>(start),
                             end - start);
    }
  }
  try {
    if (req->content_len > MaxGzipSize) {
      httpd_resp_set_status(req, "413 Content Too Large");
      return httpd_resp_sendstr(req, "Corps trop volumineux");
    }
    std::string body(req->content_len, '\0');
    size_t received = 0;
    while (received < body.size()) {
      int n = httpd_req_recv(req, &body[received],
                             std::min(body.size() - received, size_t(4096)));
      if (n <= 0) {
        httpd_resp_set_status(req, "408 Request Timeout");
        return httpd_resp_sendstr(req, "Requête interrompue");
      }
      received += size_t(n);
    }
    std::map<std::string, std::string> headers;
    for (auto name : {"X-DBC-Hash", "X-DBC-Size"}) {
      size_t n = httpd_req_get_hdr_value_len(req, name);
      if (n > 0) {
        if (n > 80)
          throw std::runtime_error("En-tête trop long");
        std::string value(n + 1, '\0');
        if (httpd_req_get_hdr_value_str(req, name, &value[0], value.size()) ==
            ESP_OK) {
          value.resize(n);
          headers[std::strcmp(name, "X-DBC-Hash") == 0 ? "x-dbc-hash"
                                                       : "x-dbc-size"] = value;
        }
      }
    }
    HttpResponse response;
    {
      Lock lock;
      response = engine->http(method, url, body, headers);
    }
    if (path == "/api/status" && response.status == 200) {
      Json s(response.body);
      s.put("filesystem_ready", filesystemReady);
      s.put("spiram_free_at_allocation", initialFreeSpiram);
      s.put("ring_bytes", ringBytes);
      s.put("keys_configured", pinsReady);
      if (!filesystemReady)
        s.put("storage_error", "LittleFS non monte : initialiser explicitement storage.bin");
      response.body = s.dump();
    }
    std::string status = std::to_string(response.status) +
                         (response.status == 200 ? " OK" : " Error");
    httpd_resp_set_status(req, status.c_str());
    httpd_resp_set_type(req, response.type.c_str());
    httpd_resp_set_hdr(req, "Cache-Control", "no-store");
    for (auto &h : response.headers)
      httpd_resp_set_hdr(req, h.first.c_str(), h.second.c_str());
    if (!response.file.empty()) {
      FILE *f = std::fopen(response.file.c_str(), "rb");
      if (!f) {
        httpd_resp_set_status(req, "500 Storage Error");
        return httpd_resp_sendstr(req, "Archive indisponible");
      }
      char buffer[2048];
      size_t n;
      esp_err_t rc = ESP_OK;
      while ((n = std::fread(buffer, 1, sizeof(buffer), f)) && rc == ESP_OK)
        rc = httpd_resp_send_chunk(req, buffer, n);
      bool failed = std::ferror(f);
      std::fclose(f);
      if (rc != ESP_OK || failed)
        return ESP_FAIL;
      return httpd_resp_send_chunk(req, nullptr, 0);
    }
    return httpd_resp_send(req, response.body.data(), response.body.size());
  } catch (const std::exception &e) {
    httpd_resp_set_status(req, "400 Bad Request");
    return httpd_resp_sendstr(req, e.what());
  }
}
void startNetwork() {
  ESP_ERROR_CHECK(esp_netif_init());
  ESP_ERROR_CHECK(esp_event_loop_create_default());
  esp_netif_create_default_wifi_ap();
  wifi_init_config_t init = WIFI_INIT_CONFIG_DEFAULT();
  ESP_ERROR_CHECK(esp_wifi_init(&init));
  ESP_ERROR_CHECK(esp_wifi_set_storage(WIFI_STORAGE_RAM));
  wifi_config_t ap{};
  std::strncpy(reinterpret_cast<char *>(ap.ap.ssid), CONFIG_CAN_WIFI_SSID,
               sizeof(ap.ap.ssid) - 1);
  ap.ap.ssid_len = std::strlen(CONFIG_CAN_WIFI_SSID);
  ap.ap.channel = 6;
  ap.ap.max_connection = 2;
  const char *password = CONFIG_CAN_WIFI_PASSWORD;
  std::strncpy(reinterpret_cast<char *>(ap.ap.password), password,
               sizeof(ap.ap.password) - 1);
  ap.ap.authmode =
      std::strlen(password) >= 8 ? WIFI_AUTH_WPA2_PSK : WIFI_AUTH_OPEN;
  ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_AP));
  ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_AP, &ap));
  ESP_ERROR_CHECK(esp_wifi_start());
  httpd_config_t config = HTTPD_DEFAULT_CONFIG();
  config.uri_match_fn = httpd_uri_match_wildcard;
  config.stack_size = 12288;
  config.max_uri_handlers = 2;
  config.max_open_sockets = 3;
  config.recv_wait_timeout = 5;
  config.send_wait_timeout = 5;
  config.lru_purge_enable = true;
  httpd_handle_t http = nullptr;
  ESP_ERROR_CHECK(httpd_start(&http, &config));
  httpd_uri_t get{};
  get.uri = "/*";
  get.method = HTTP_GET;
  get.handler = webHandler;
  ESP_ERROR_CHECK(httpd_register_uri_handler(http, &get));
  httpd_uri_t post = get;
  post.method = HTTP_POST;
  ESP_ERROR_CHECK(httpd_register_uri_handler(http, &post));
}
} // namespace
extern "C" void app_main() {
  initializePanicSnapshot();
  auto nvs = nvs_flash_init();
  if (nvs != ESP_OK) {
    ESP_LOGE(Tag, "NVS indisponible: %s (aucun effacement automatique)",
             esp_err_to_name(nvs));
    return;
  }
  esp_vfs_littlefs_conf_t fs{};
  fs.base_path = "/storage";
  fs.partition_label = "storage";
  fs.format_if_mount_failed = false;
  fs.dont_mount = false;
  auto mounted = esp_vfs_littlefs_register(&fs);
  filesystemReady = mounted == ESP_OK;
  if (!filesystemReady)
    ESP_LOGE(Tag,
             "LittleFS non monte: %s. Initialiser explicitement l'image "
             "storage.bin.",
             esp_err_to_name(mounted));
  mutex = xSemaphoreCreateMutex();
  if (!mutex) {
    ESP_LOGE(Tag, "Mutex indisponible");
    return;
  }
  // Validate all CAN/KEY collisions before either driver touches any GPIO.
  auto pinError = physicalCanConfigError(canBuses, configuredKeys);
  if (pinError.empty())
    setupPins();
  else
    ESP_LOGE(Tag, "Configuration CAN/KEY: %s", pinError.c_str());
  // Drivers, ISR queues and semaphores exist before ring memory is measured.
  if (!physical.prepare())
    ESP_LOGE(Tag, "Preparation CAN: %s", physical.error().c_str());
  char boot[24];
  std::snprintf(boot, sizeof(boot), "%08lx%08lx",
                static_cast<unsigned long>(esp_random()),
                static_cast<unsigned long>(esp_random()));
  engine.reset(new Bridge("/storage", boot));
  engine->setFirmwareInfo(firmwareIdentity());
  engine->enableAutonomousCapture();
  engine->setGpio(outputKeys);
  usb_serial_jtag_driver_config_t usb{};
  usb.tx_buffer_size = 8192;
  usb.rx_buffer_size = 4096;
  ESP_ERROR_CHECK(usb_serial_jtag_driver_install(&usb));
  if (xTaskCreate(usbTask, "can-usb", 12288, nullptr, 5, nullptr) != pdPASS) {
    ESP_LOGE(Tag, "Tache USB indisponible");
    return;
  }
  startNetwork();
  // All persistent services, driver queues and task stacks exist before this
  // sample.
  initialFreeSpiram = heap_caps_get_free_size(MALLOC_CAP_SPIRAM);
  size_t capacity = (initialFreeSpiram / 2) / sizeof(Frame);
  Frame *memory = nullptr;
  if (capacity)
    memory = static_cast<Frame *>(heap_caps_malloc(
        capacity * sizeof(Frame), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
  if (!memory) {
    ESP_LOGE(
        Tag,
        "Allocation SPIRAM impossible (libre=%u); repli RAM interne explicite",
        unsigned(initialFreeSpiram));
    capacity = 256;
    memory = static_cast<Frame *>(heap_caps_malloc(
        capacity * sizeof(Frame), MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT));
  }
  if (!memory) {
    ESP_LOGE(Tag, "Aucun tampon disponible");
    return;
  }
  ringBytes = capacity * sizeof(Frame);
  engine->initRing(memory, capacity);
  if (!engine->setHardwareBackend(physical))
    ESP_LOGE(Tag, "CAN physique indisponible (sans repli simule): %s",
             physical.error().c_str());
  engine->setUsbHost(usb_serial_jtag_is_connected());
  engine->tick(uint64_t(esp_timer_get_time()));
  ready.store(true);
  ESP_LOGI(
      Tag,
      "CAN physique: tampon %u trames / %u octets. Web http://192.168.4.1/ "
      "; USB JSON uniquement",
      unsigned(capacity), unsigned(ringBytes));
  for (;;) {
    {
      Lock lock;
      engine->setUsbHost(usb_serial_jtag_is_connected());
      engine->tick(uint64_t(esp_timer_get_time()));
    }
    vTaskDelay(pdMS_TO_TICKS(5));
  }
}
