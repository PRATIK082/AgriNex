idf_component_register(
    SRCS "src/agx_scan_engine.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core as7265x agx_device agx_storage led_control nvs_flash
             esp_timer esp_hw_support
)
