cmake_minimum_required(VERSION 3.22)
project(sump_mlc_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(sump_mlc_bridge SHARED
    mlc_jni_bridge.cpp
    mlc_metric_hooks.cpp
)

target_include_directories(sump_mlc_bridge PRIVATE
    ${CMAKE_SOURCE_DIR}/../../../../agent/include
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(sump_mlc_bridge
    ${log-lib}
    ${android-lib}
)
