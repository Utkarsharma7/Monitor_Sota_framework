cmake_minimum_required(VERSION 3.22)
project(sump_agent LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(sump_agent STATIC
    src/agent.cpp
    src/cpu_sampler.cpp
    src/memory_sampler.cpp
    src/gpu_sampler.cpp
    src/thermal_sampler.cpp
    src/power_sampler.cpp
    src/ring_buffer.cpp
    src/transport.cpp
)

target_include_directories(sump_agent PUBLIC
    ${CMAKE_SOURCE_DIR}/include
)

# Also build the JNI shared lib for Android
add_library(sump_agent_jni SHARED
    src/agent_jni.cpp
)

target_link_libraries(sump_agent_jni
    sump_agent
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(sump_agent
    ${log-lib}
    ${android-lib}
)

target_link_libraries(sump_agent_jni
    ${log-lib}
    ${android-lib}
)
