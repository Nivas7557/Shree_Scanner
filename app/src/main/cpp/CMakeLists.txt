cmake_minimum_required(VERSION 3.22.1)
project("lumenscan_native")

# Build the high-performance C++17 native document scanner engine shared library
add_library(
    lumenscan_native
    SHARED
    scanner_native.cpp
)

# Enforce C++17 standard and aggressive O3 vectorization/unrolling for fast image warping & filtering
set_target_properties(
    lumenscan_native
    PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
)

target_compile_options(
    lumenscan_native
    PRIVATE
    -std=c++17
    -O3
    -ffast-math
    -funroll-loops
    -fvisibility=hidden
)

if(DEFINED OFFICIAL_CERT_SHA256 AND NOT "${OFFICIAL_CERT_SHA256}" STREQUAL "")
    target_compile_definitions(lumenscan_native PRIVATE OFFICIAL_CERT_SHA256="${OFFICIAL_CERT_SHA256}")
else()
    target_compile_definitions(lumenscan_native PRIVATE OFFICIAL_CERT_SHA256="")
endif()

find_library(
    log-lib
    log
)

find_library(
    jnigraphics-lib
    jnigraphics
)

# Link Android bitmap pixel access (jnigraphics) and native logging
target_link_libraries(
    lumenscan_native
    ${jnigraphics-lib}
    ${log-lib}
)
