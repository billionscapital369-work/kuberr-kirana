cmake_minimum_required(VERSION 3.22.1)
project(kuberr_needle_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_library(log-lib log)

add_library(kuberr_needle_jni SHARED
    kuberr_needle_jni.cpp
)

target_include_directories(kuberr_needle_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/needle
)

# 16 KB page-size alignment for Android 15/16 devices.
target_link_options(kuberr_needle_jni PRIVATE
    "-Wl,-z,max-page-size=16384"
)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    add_library(needle_static STATIC IMPORTED)
    set_target_properties(needle_static PROPERTIES
        IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/third_party/needle/libneedle.a
    )
    target_compile_definitions(kuberr_needle_jni PRIVATE KUBERR_HAS_NEEDLE_ARM64=1)
    target_link_libraries(kuberr_needle_jni
        needle_static
        ${log-lib}
        m
        dl
    )
else()
    target_compile_definitions(kuberr_needle_jni PRIVATE KUBERR_HAS_NEEDLE_ARM64=0)
    target_link_libraries(kuberr_needle_jni
        ${log-lib}
    )
endif()
