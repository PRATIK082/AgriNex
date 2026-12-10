idf_component_register(
    SRCS "src/agx_wifi.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core agx_device esp_wifi esp_netif esp_event espressif__mdns
             esp_hw_support
)
