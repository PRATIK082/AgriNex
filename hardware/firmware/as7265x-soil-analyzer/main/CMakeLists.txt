idf_component_register(
    SRCS "app_main.c"
    INCLUDE_DIRS "."
    REQUIRES agx_core agx_device agx_storage scan_engine led_control agx_http
             agx_ws wifi_manager nvs_flash
)
