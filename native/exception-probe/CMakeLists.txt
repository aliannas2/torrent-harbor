# SPDX-License-Identifier: GPL-3.0-or-later
# Exception-boundary probe (scripts/android_engine.py probe). Two probe libraries share one
# source and differ only in the version script: the engine's exports.map and the pre-N1
# control. Both link the staged libtorrent like libqbtengine.so.
cmake_minimum_required(VERSION 3.30)
project(qbt_exception_probe LANGUAGES C CXX)

find_package(LibtorrentRasterbar REQUIRED CONFIG)

set(ENGINE_EXPORTS "${CMAKE_CURRENT_SOURCE_DIR}/../android-engine/exports.map")

foreach(variant IN ITEMS engine legacy)
    set(target qbt_exception_probe_${variant})
    if(variant STREQUAL "engine")
        set(map "${ENGINE_EXPORTS}")
    else()
        set(map "${CMAKE_CURRENT_SOURCE_DIR}/legacy-exports.map")
    endif()
    add_library(${target} SHARED probe.cpp)
    target_link_libraries(${target} PRIVATE LibtorrentRasterbar::torrent-rasterbar)
    target_link_options(${target} PRIVATE "-Wl,--version-script=${map}" "-Wl,--no-undefined")
    set_property(TARGET ${target} APPEND PROPERTY LINK_DEPENDS "${map}")
endforeach()

add_executable(qbt_exception_probe runner.c)
target_link_libraries(qbt_exception_probe PRIVATE dl)
