# SPDX-License-Identifier: GPL-3.0-or-later
# Minimal downstream consumer of the staged arm64-v8a zlib/OpenSSL prefix. It must be configured
# with QBT_ANDROID_LIBS_PREFIX and links only through explicit paths / the staged OpenSSL CMake
# package, so the NDK sysroot libz cannot be picked up silently. Not run on a device.
cmake_minimum_required(VERSION 3.30)
project(qbt_android_libs_consumer LANGUAGES C)

if(NOT QBT_ANDROID_LIBS_PREFIX)
    message(FATAL_ERROR "Set QBT_ANDROID_LIBS_PREFIX to the staged target prefix")
endif()

set(ZLIB_INCLUDE_DIR "${QBT_ANDROID_LIBS_PREFIX}/include" CACHE PATH "" FORCE)
set(ZLIB_LIBRARY "${QBT_ANDROID_LIBS_PREFIX}/lib/libqbt_z.so" CACHE FILEPATH "" FORCE)
find_package(ZLIB 1.3.1 EXACT REQUIRED)
set(OpenSSL_DIR "${QBT_ANDROID_LIBS_PREFIX}/lib/cmake/OpenSSL" CACHE PATH "" FORCE)
set(OPENSSL_USE_STATIC_LIBS FALSE)
find_package(OpenSSL 3.5.9 EXACT CONFIG REQUIRED)

foreach(target ZLIB::ZLIB OpenSSL::Crypto OpenSSL::SSL)
    get_target_property(location ${target} IMPORTED_LOCATION)
    message(STATUS "qbt-consumer: ${target} -> ${location}")
endforeach()

add_library(qbt_android_libs_probe SHARED probe.c)
target_link_libraries(qbt_android_libs_probe PUBLIC ZLIB::ZLIB OpenSSL::SSL OpenSSL::Crypto)
target_link_options(qbt_android_libs_probe PRIVATE "-Wl,--trace")
add_executable(qbt_android_libs_probe_exe probe_main.c)
set_target_properties(qbt_android_libs_probe_exe PROPERTIES OUTPUT_NAME qbt_android_libs_probe)
target_link_libraries(qbt_android_libs_probe_exe PRIVATE qbt_android_libs_probe)
# With every staged library on the executable's link line, lld also proves that their own
# undefined symbols resolve against each other and the API-30 NDK stubs.
target_link_options(qbt_android_libs_probe_exe PRIVATE "-Wl,--no-allow-shlib-undefined")
