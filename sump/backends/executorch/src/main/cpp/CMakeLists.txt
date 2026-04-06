cmake_minimum_required(VERSION 3.22)
project(sump_et_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(sump_et_bridge SHARED
    et_jni_bridge.cpp
    et_event_tracer.cpp
)

target_include_directories(sump_et_bridge PRIVATE
    ${CMAKE_SOURCE_DIR}/../../../../agent/include
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(sump_et_bridge
    ${log-lib}
    ${android-lib}
)
