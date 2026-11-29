# SPDX-License-Identifier: GPL-3.0-or-later
cmake_minimum_required(VERSION 3.24)
project(qbt_peer_fixture LANGUAGES CXX)

find_package(LibtorrentRasterbar 2.0.11 EXACT CONFIG REQUIRED)
add_executable(qbt-peer-fixture seeder.cpp)
target_compile_features(qbt-peer-fixture PRIVATE cxx_std_17)
target_link_libraries(qbt-peer-fixture PRIVATE LibtorrentRasterbar::torrent-rasterbar)
