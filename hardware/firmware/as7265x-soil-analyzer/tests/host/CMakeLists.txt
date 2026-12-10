# SPDX-License-Identifier: Apache-2.0
cmake_minimum_required(VERSION 3.16)
project(agrinex_agx_host_tests LANGUAGES C)

set(CMAKE_C_STANDARD 17)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_C_EXTENSIONS OFF)

enable_testing()

set(AGX_FIRMWARE_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../..")
set(AGX_CORE_DIR "${AGX_FIRMWARE_ROOT}/components/agx_core")
set(AS7265X_DIR "${AGX_FIRMWARE_ROOT}/components/as7265x")

add_library(agx_core STATIC
    "${AGX_CORE_DIR}/src/agx_core.c"
    "${AGX_CORE_DIR}/src/agx_crc32.c"
    "${AGX_CORE_DIR}/src/agx_frame.c"
    "${AGX_CORE_DIR}/src/agx_json.c"
    "${AGX_CORE_DIR}/src/agx_qc.c"
    "${AGX_CORE_DIR}/src/agx_scan.c"
    "${AGX_CORE_DIR}/src/agx_sha256.c"
    "${AGX_CORE_DIR}/src/agx_spectral.c"
    "${AGX_CORE_DIR}/src/agx_state.c"
)
target_include_directories(agx_core PUBLIC "${AGX_CORE_DIR}/include")

add_library(as7265x_host STATIC "${AS7265X_DIR}/src/as7265x.c")
target_include_directories(as7265x_host PUBLIC "${AS7265X_DIR}/include")
target_link_libraries(as7265x_host PUBLIC agx_core)

get_filename_component(AGX_FRAME_VECTOR
    "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../protocol/vectors/frame-hex.txt" ABSOLUTE)

add_executable(agx_host_tests
    test_main.c
    test_frames.c
    test_spectral.c
    test_qc.c
    test_state.c
    test_json.c
    test_sha.c
    test_as7265x.c
)
target_compile_definitions(agx_host_tests PRIVATE
    AGX_FRAME_VECTOR_FILE="${AGX_FRAME_VECTOR}"
)
target_link_libraries(agx_host_tests PRIVATE agx_core as7265x_host)

if(MSVC)
    target_compile_options(agx_core PRIVATE /W4 /D_CRT_SECURE_NO_WARNINGS)
    target_compile_options(as7265x_host PRIVATE /W4 /D_CRT_SECURE_NO_WARNINGS)
    target_compile_options(agx_host_tests PRIVATE /W4 /D_CRT_SECURE_NO_WARNINGS)
else()
    target_compile_options(agx_core PRIVATE -Wall -Wextra -Wpedantic)
    target_compile_options(as7265x_host PRIVATE -Wall -Wextra -Wpedantic)
    target_compile_options(agx_host_tests PRIVATE -Wall -Wextra -Wpedantic)
    target_link_libraries(agx_host_tests PRIVATE m)
endif()

add_test(NAME agx_host_tests COMMAND agx_host_tests)
