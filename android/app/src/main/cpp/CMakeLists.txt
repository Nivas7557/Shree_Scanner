cmake_minimum_required(VERSION 3.22.1)
project("lumenscan_native")

add_library(
    lumenscan_native
    SHARED
    scanner_native.cpp
)

find_library(
    log-lib
    log
)

find_library(
    jnigraphics-lib
    jnigraphics
)

target_link_libraries(
    lumenscan_native
    ${jnigraphics-lib}
    ${log-lib}
)
