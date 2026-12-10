idf_component_register(
    SRCS "src/agx_ws.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core agx_device scan_engine esp_http_server esp_timer
)
