# SPDX-License-Identifier: GPL-3.0-or-later
# Minimal NDK compiler/linker check: a C++20 shared library using exceptions/RTTI
# through libc++_shared, and an executable linked against it. Not run on a device.
cmake_minimum_required(VERSION 3.22)
project(qbt_toolchain_smoke LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

add_library(qbt_toolchain_smoke SHARED smoke_lib.cpp)
target_link_libraries(qbt_toolchain_smoke PRIVATE log)
add_executable(qbt_toolchain_smoke_exe smoke_main.cpp)
set_target_properties(qbt_toolchain_smoke_exe PROPERTIES OUTPUT_NAME qbt_toolchain_smoke)
target_link_libraries(qbt_toolchain_smoke_exe PRIVATE qbt_toolchain_smoke)
