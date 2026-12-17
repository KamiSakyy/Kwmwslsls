cmake_minimum_required(VERSION 3.22.1)
project("c++_shared")

set(DEF_FILE "${CMAKE_CURRENT_SOURCE_DIR}/media_strings.def")
set(GEN_HEADER "${CMAKE_CURRENT_BINARY_DIR}/encrypted_payload.h")
set(SCRIPT_FILE "${CMAKE_CURRENT_SOURCE_DIR}/build_native_payload.py")

# Execute build-time encryption at configure time
execute_process(
    COMMAND python3 ${SCRIPT_FILE} ${DEF_FILE} ${GEN_HEADER}
    RESULT_VARIABLE ENC_RES
)
if(NOT ENC_RES EQUAL 0)
    message(FATAL_ERROR "Build-time native payload encryption failed")
endif()

# Re-run encryption if media_strings.def or build_native_payload.py changes
add_custom_command(
    OUTPUT ${GEN_HEADER}
    COMMAND python3 ${SCRIPT_FILE} ${DEF_FILE} ${GEN_HEADER}
    DEPENDS ${DEF_FILE} ${SCRIPT_FILE}
    COMMENT "Encrypting native media endpoints at build time"
)

include_directories(${CMAKE_CURRENT_BINARY_DIR})

add_library(
    cxx_shared
    SHARED
    native_media.c
    ${GEN_HEADER}
)

set_target_properties(
    cxx_shared
    PROPERTIES OUTPUT_NAME "c++_shared"
)

find_library(
    log-lib
    log
)

target_compile_options(
    cxx_shared
    PRIVATE
    -O3
    -DNDEBUG
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -fomit-frame-pointer
    -ffunction-sections
    -fdata-sections
)

target_link_libraries(
    cxx_shared
    -Wl,--gc-sections
    -Wl,-s
    -Wl,-z,relro
    -Wl,-z,now
    -Wl,-z,max-page-size=16384
    ${log-lib}
)
