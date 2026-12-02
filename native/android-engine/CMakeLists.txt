# SPDX-License-Identifier: GPL-3.0-or-later
# Android engine library: the pinned qBittorrent tree (exported and patched by
# scripts/android_engine.py) built with QBT_ANDROID_ENGINE, plus the lifecycle JNI bridge.
# Output: libqbtengine.so exporting JNI_OnLoad and Boost/libtorrent RTTI (see exports.map).
cmake_minimum_required(VERSION 3.30)
project(qbt_android_engine LANGUAGES C CXX)

if(NOT QBT_SOURCE_DIR OR NOT EXISTS "${QBT_SOURCE_DIR}/src/app/main.cpp")
    message(FATAL_ERROR "Set QBT_SOURCE_DIR to the patched qBittorrent export")
endif()

# Upstream install rules describe the desktop executable; staging is done by the script.
set(CMAKE_SKIP_INSTALL_RULES ON)
set(QBT_ANDROID_ENGINE ON)
add_subdirectory("${QBT_SOURCE_DIR}" qbittorrent)

if(NOT TARGET qbt_app)
    message(FATAL_ERROR "qBittorrent did not define qbt_app")
endif()
get_target_property(qbt_app_type qbt_app TYPE)
if(NOT qbt_app_type STREQUAL "SHARED_LIBRARY")
    message(FATAL_ERROR "qbt_app is ${qbt_app_type}; the Android engine patch was not applied")
endif()

target_sources(qbt_app PRIVATE src/bridge.cpp src/qbtandroidhooks.h)
target_include_directories(qbt_app PRIVATE src)
target_compile_definitions(qbt_base PRIVATE QBT_ANDROID_ENGINE)
target_include_directories(qbt_base PRIVATE src)
target_link_libraries(qbt_app PRIVATE log)
set_target_properties(qbt_app PROPERTIES
    OUTPUT_NAME qbtengine
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}")
target_link_options(qbt_app PRIVATE
    "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map"
    "-Wl,--no-undefined")
set_property(TARGET qbt_app APPEND PROPERTY LINK_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
