idf_component_register(
    SRCS "src/agx_device.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core as7265x driver nvs_flash esp_timer esp_hw_support
             esp_system
)
