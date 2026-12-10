idf_component_register(
    SRCS "src/agx_storage.c"
    INCLUDE_DIRS "include"
    REQUIRES agx_core agx_device joltwallet__littlefs
)
