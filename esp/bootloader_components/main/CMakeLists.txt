idf_component_register(SRCS "bootloader_start.c" "../../recovery/recovery.c"
    INCLUDE_DIRS "../../recovery" REQUIRES bootloader bootloader_support hal efuse spi_flash esp_app_format)
idf_build_get_property(scripts BOOTLOADER_LINKER_SCRIPT)
target_linker_script(${COMPONENT_LIB} INTERFACE "${scripts}")
