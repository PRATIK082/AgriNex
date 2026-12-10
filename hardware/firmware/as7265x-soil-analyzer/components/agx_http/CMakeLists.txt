idf_component_register(
    SRCS "src/agx_http.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core agx_device agx_storage scan_engine agx_ws
             esp_http_server json
)
