set(CORE ../core)
set(VENDOR ../third_party)
idf_component_register(
    SRCS main.cpp ${CORE}/bridge.cpp ${CORE}/storage.cpp ${CORE}/sha256.cpp
         ${VENDOR}/cjson/cJSON.c ${VENDOR}/miniz/miniz.c ${VENDOR}/miniz/miniz_tinfl.c
    INCLUDE_DIRS ${CORE} ${VENDOR}/cjson ${VENDOR}/miniz
    REQUIRES nvs_flash esp_wifi esp_netif esp_http_server esp_driver_usb_serial_jtag
             esp_driver_gpio esp_timer esp_psram joltwallet__littlefs
)
target_compile_features(${COMPONENT_LIB} PUBLIC cxx_std_17)
target_compile_definitions(${COMPONENT_LIB} PRIVATE MINIZ_NO_ARCHIVE_APIS MINIZ_NO_DEFLATE_APIS MINIZ_NO_ZLIB_COMPATIBLE_NAMES MINIZ_NO_STDIO)
foreach(ASSET index.html style.css app.js dbc.js)
    configure_file(${CMAKE_CURRENT_LIST_DIR}/../web/${ASSET} ${CMAKE_CURRENT_BINARY_DIR}/${ASSET} COPYONLY)
    target_add_binary_data(${COMPONENT_LIB} ${CMAKE_CURRENT_BINARY_DIR}/${ASSET} BINARY)
endforeach()
littlefs_create_partition_image(storage ../fs)
