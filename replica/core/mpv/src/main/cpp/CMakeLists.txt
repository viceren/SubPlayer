cmake_minimum_required(VERSION 3.22.1)
project(mpvbridge C)

set(CMAKE_C_STANDARD 11)

add_library(player SHARED mpv_jni.c)

find_library(log-lib log)
target_link_libraries(player ${log-lib})

# libmpv 集成时追加：
#   find_package(mpv REQUIRED) 或 add_subdirectory(third_party/mpv-android)
#   target_link_libraries(player mpv)
# 许可证前置条件见 REPLICA-SPEC.md 第 19 节。

if(NOT DEFINED ANDROID_ABI)
    message(WARNING "ANDROID_ABI 未定义，nativeBuild 需要 arm64-v8a")
endif()
