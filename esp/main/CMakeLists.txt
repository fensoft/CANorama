set(CORE ../core)
set(VENDOR ../third_party)
idf_component_register(
    SRCS main.cpp physical_can.cpp panic_snapshot.cpp ${CORE}/bridge.cpp ${CORE}/storage.cpp ${CORE}/sha256.cpp ${CORE}/capture.cpp ${CORE}/plugin.cpp
         ${VENDOR}/cjson/cJSON.c ${VENDOR}/miniz/miniz.c ${VENDOR}/miniz/miniz_tinfl.c ${VENDOR}/miniz/miniz_tdef.c
    INCLUDE_DIRS ${CORE} ${VENDOR}/cjson ${VENDOR}/miniz
    REQUIRES nvs_flash esp_wifi esp_netif esp_http_server esp_driver_usb_serial_jtag
             esp_driver_gpio esp_driver_twai esp_timer esp_psram joltwallet__littlefs
             app_update esp_app_format spi_flash bootloader_support esp_hw_support
)
target_compile_features(${COMPONENT_LIB} PUBLIC cxx_std_17)
target_link_libraries(${COMPONENT_LIB} INTERFACE "-Wl,--wrap=esp_panic_handler")
# Capture measured application call frames, not only the storage leaf functions.
target_compile_options(${COMPONENT_LIB} PRIVATE -fstack-usage)
# Mirror panic output to native USB without routing ordinary logs through the
# JSON transport. This is scoped to the app's panic translation unit: neither
# SDK files nor the frozen second-stage loader are modified.
idf_component_get_property(PANIC_LIB esp_system COMPONENT_LIB)
idf_component_get_property(PANIC_DIR esp_system COMPONENT_DIR)
set_property(SOURCE "${PANIC_DIR}/panic.c" TARGET_DIRECTORY ${PANIC_LIB}
             APPEND PROPERTY COMPILE_DEFINITIONS CONFIG_ESP_CONSOLE_SECONDARY_USB_SERIAL_JTAG=1)
if(CONFIG_ESP32C5_REV_MIN_FULL LESS 100)
    # d930a386's cache-safe TWAI callback validation uses esp_ptr_in_iram but
    # omits its declaration. Supply the header from the project, no SDK edits.
    idf_component_get_property(TWAI_LIB esp_driver_twai COMPONENT_LIB)
    target_compile_options(${TWAI_LIB} PRIVATE -include esp_memory_utils.h)
endif()
target_compile_definitions(${COMPONENT_LIB} PRIVATE MINIZ_NO_ARCHIVE_APIS MINIZ_NO_ZLIB_COMPATIBLE_NAMES MINIZ_NO_STDIO)
foreach(ASSET index.html style.css app.js dbc.js i18n.js)
    configure_file(${CMAKE_CURRENT_LIST_DIR}/../web/${ASSET} ${CMAKE_CURRENT_BINARY_DIR}/${ASSET} COPYONLY)
    target_add_binary_data(${COMPONENT_LIB} ${CMAKE_CURRENT_BINARY_DIR}/${ASSET} BINARY)
endforeach()
littlefs_create_partition_image(storage ../fs)

# Keep measured stack budgets for DBC validation on the 12 KiB USB/main tasks.
set_source_files_properties(${CORE}/storage.cpp PROPERTIES COMPILE_OPTIONS "-fstack-usage")
