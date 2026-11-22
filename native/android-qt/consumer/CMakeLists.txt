# SPDX-License-Identifier: GPL-3.0-or-later
# Minimal downstream consumer of the arm64-v8a target Qt prefix plus the staged zlib/OpenSSL
# prefix. Configure with Qt6_DIR, QT_HOST_PATH and explicit ZLIB_*/OPENSSL_* paths (see
# scripts/android_qt.py consumer) so the NDK sysroot libz cannot be selected silently.
# Compile/link only; nothing here is run on a device or emulator.
cmake_minimum_required(VERSION 3.30)
project(qbt_android_qt_consumer LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(Qt6 6.10.0 EXACT REQUIRED COMPONENTS Core CorePrivate Network Sql Xml)
find_package(ZLIB 1.3.1 EXACT REQUIRED)
set(OPENSSL_USE_STATIC_LIBS FALSE)
find_package(OpenSSL 3.5.9 EXACT REQUIRED)

set(probe_targets Qt6::Core Qt6::Network Qt6::Sql Qt6::Xml Qt6::QTlsBackendOpenSSLPlugin
    Qt6::QSQLiteDriverPlugin ZLIB::ZLIB OpenSSL::SSL OpenSSL::Crypto)
foreach(target IN LISTS probe_targets)
    if(NOT TARGET ${target})
        message(FATAL_ERROR "${target} is not provided by the target Qt/staged prefixes")
    endif()
    get_target_property(location ${target} LOCATION)
    message(STATUS "qbt-qt-consumer: ${target} -> ${location}")
endforeach()

add_library(qbt_android_qt_probe SHARED probe.cpp)
target_link_libraries(qbt_android_qt_probe PUBLIC Qt6::Core Qt6::CorePrivate Qt6::Network
    Qt6::Sql Qt6::Xml ZLIB::ZLIB OpenSSL::SSL OpenSSL::Crypto)
target_link_options(qbt_android_qt_probe PRIVATE "-Wl,--trace")

# The executable links the probe and both plugins with --no-allow-shlib-undefined, so lld proves
# that every undefined symbol in Qt, the plugins and the staged libraries resolves against the
# prefixes and the API-30 NDK stubs.
add_executable(qbt_android_qt_probe_exe probe_main.cpp)
set_target_properties(qbt_android_qt_probe_exe PROPERTIES OUTPUT_NAME qbt_android_qt_probe)
get_target_property(tls_plugin Qt6::QTlsBackendOpenSSLPlugin LOCATION)
get_target_property(sqlite_plugin Qt6::QSQLiteDriverPlugin LOCATION)
target_link_libraries(qbt_android_qt_probe_exe PRIVATE qbt_android_qt_probe
    "${tls_plugin}" "${sqlite_plugin}")
target_link_options(qbt_android_qt_probe_exe PRIVATE "-Wl,--no-allow-shlib-undefined"
    "-Wl,--trace")
