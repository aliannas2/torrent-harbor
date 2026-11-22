# SPDX-License-Identifier: GPL-3.0-or-later
# Minimal downstream consumer of the installed arm64-v8a libtorrent package. It is configured with
# LibtorrentRasterbar_DIR, Boost_DIR and explicit OPENSSL_* paths (see
# scripts/android_libtorrent.py consumer), so neither a host package nor the NDK sysroot can be
# selected silently. Compile/link only; nothing here is run on a device or emulator.
cmake_minimum_required(VERSION 3.30)
project(qbt_android_libtorrent_consumer LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# The libtorrent package re-finds OpenSSL and Boost through find_dependency(); pin both first.
set(OPENSSL_USE_STATIC_LIBS FALSE)
find_package(OpenSSL 3.5.9 EXACT REQUIRED)
find_package(Boost 1.88.0 EXACT CONFIG REQUIRED)
find_package(LibtorrentRasterbar 2.0.14 EXACT CONFIG REQUIRED)

foreach(target LibtorrentRasterbar::torrent-rasterbar OpenSSL::SSL OpenSSL::Crypto)
    if(NOT TARGET ${target})
        message(FATAL_ERROR "${target} is not provided by the staged prefixes")
    endif()
    get_target_property(location ${target} LOCATION)
    message(STATUS "qbt-lt-consumer: ${target} -> ${location}")
endforeach()
get_target_property(boost_includes Boost::headers INTERFACE_INCLUDE_DIRECTORIES)
message(STATUS "qbt-lt-consumer: Boost::headers -> ${boost_includes}")
get_target_property(lt_defines LibtorrentRasterbar::torrent-rasterbar
    INTERFACE_COMPILE_DEFINITIONS)
message(STATUS "qbt-lt-consumer-defines: ${lt_defines}")
get_target_property(lt_links LibtorrentRasterbar::torrent-rasterbar INTERFACE_LINK_LIBRARIES)
message(STATUS "qbt-lt-consumer-links: ${lt_links}")

add_library(qbt_android_libtorrent_probe SHARED probe.cpp)
target_link_libraries(qbt_android_libtorrent_probe PUBLIC
    LibtorrentRasterbar::torrent-rasterbar)
target_link_options(qbt_android_libtorrent_probe PRIVATE "-Wl,--trace")

# The executable links the probe (and through it libtorrent, libssl_3, libcrypto_3) with
# --no-allow-shlib-undefined, so lld proves that every undefined symbol in libtorrent and the
# staged libraries resolves against the prefixes and the API-30 NDK stubs.
add_executable(qbt_android_libtorrent_probe_exe probe_main.cpp)
set_target_properties(qbt_android_libtorrent_probe_exe PROPERTIES
    OUTPUT_NAME qbt_android_libtorrent_probe)
target_link_libraries(qbt_android_libtorrent_probe_exe PRIVATE qbt_android_libtorrent_probe)
target_link_options(qbt_android_libtorrent_probe_exe PRIVATE "-Wl,--no-allow-shlib-undefined"
    "-Wl,--trace")
