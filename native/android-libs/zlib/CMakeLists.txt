# SPDX-License-Identifier: GPL-3.0-or-later
# Wrapper around the unmodified zlib 1.3.1 CMakeLists.txt for Android.
# The shared library is renamed to libqbt_z.so with SONAME libqbt_z.so: libz.so is a public
# Android system library already loaded in every app process, so a bundled "libz.so" would be
# resolved to the system copy instead of this build. Versioned names (libz.so.1) cannot be
# packaged in an APK either.
cmake_minimum_required(VERSION 3.30)
project(qbt_android_zlib C)

if(NOT ZLIB_SOURCE_DIR)
    message(FATAL_ERROR "Set ZLIB_SOURCE_DIR to the exported zlib source copy")
endif()

set(ZLIB_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SKIP_INSTALL_LIBRARIES ON CACHE BOOL "" FORCE)
set(SKIP_INSTALL_FILES ON CACHE BOOL "" FORCE)
add_subdirectory(${ZLIB_SOURCE_DIR} zlib)

set_target_properties(zlib PROPERTIES OUTPUT_NAME qbt_z)
set_property(TARGET zlib PROPERTY VERSION)
set_property(TARGET zlib PROPERTY SOVERSION)
set_target_properties(zlibstatic PROPERTIES EXCLUDE_FROM_ALL ON)

install(TARGETS zlib LIBRARY DESTINATION lib)
