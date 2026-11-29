// SPDX-License-Identifier: GPL-3.0-or-later
#include <libtorrent/add_torrent_params.hpp>
#include <libtorrent/bencode.hpp>
#include <libtorrent/create_torrent.hpp>
#include <libtorrent/hex.hpp>
#include <libtorrent/session.hpp>
#include <libtorrent/torrent_info.hpp>

#include <chrono>
#include <csignal>
#include <cstdint>
#include <filesystem>
#include <iostream>
#include <iterator>
#include <memory>
#include <regex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

namespace lt = libtorrent;
using namespace std::chrono_literals;

namespace
{
volatile std::sig_atomic_t stopping = 0;

void stop(int)
{
    stopping = 1;
}
}

int main(int argc, char **argv)
try
{
    if (argc != 3)
        throw std::runtime_error("Usage: qbt-peer-fixture OWNED_FILE PORT");

    const auto file = std::filesystem::canonical(argv[1]);
    const auto name = file.filename().string();
    if (!std::filesystem::is_regular_file(file))
        throw std::runtime_error("Expected a regular owned file");
    const auto size = std::filesystem::file_size(file);
    const std::string portArg = argv[2];
    if (!std::regex_match(name, std::regex {R"(owned-peer-[0-9a-f]+\.bin)"})
            || size == 0 || size > 16 * 1024 * 1024
            || !std::regex_match(portArg, std::regex {"[0-9]{4,5}"}))
        throw std::runtime_error("Expected a small owned peer fixture and an unprivileged port");
    const int port = std::stoi(portArg);
    if (port < 1024 || port > 65535)
        throw std::runtime_error("Use an unprivileged port");

    lt::file_storage files;
    files.add_file(name, size);
    lt::create_torrent builder {files, 16 * 1024, lt::create_torrent::v1_only};
    // libtorrent does not serve ut_metadata for a private torrent. Isolation comes from
    // the loopback listener and the disabled discovery transports below.
    lt::set_piece_hashes(builder, file.parent_path().string());
    std::vector<char> bytes;
    lt::bencode(std::back_inserter(bytes), builder.generate());
    auto info = std::make_shared<lt::torrent_info>(bytes.data(), bytes.size());
    const auto hash = lt::aux::to_hex(info->info_hashes().v1.to_string());

    lt::settings_pack settings;
    settings.set_str(lt::settings_pack::listen_interfaces, "127.0.0.1:" + portArg);
    settings.set_int(lt::settings_pack::max_retry_port_bind, 0);
    settings.set_bool(lt::settings_pack::enable_dht, false);
    settings.set_bool(lt::settings_pack::enable_lsd, false);
    settings.set_bool(lt::settings_pack::enable_upnp, false);
    settings.set_bool(lt::settings_pack::enable_natpmp, false);
    settings.set_bool(lt::settings_pack::enable_incoming_utp, false);
    settings.set_bool(lt::settings_pack::enable_outgoing_utp, false);
    settings.set_bool(lt::settings_pack::enable_outgoing_tcp, false);
    lt::session session {settings};
    lt::add_torrent_params add;
    add.ti = std::move(info);
    add.save_path = file.parent_path().string();
    add.flags |= lt::torrent_flags::disable_pex | lt::torrent_flags::disable_dht | lt::torrent_flags::disable_lsd;
    const auto torrent = session.add_torrent(std::move(add));
    torrent.set_upload_limit(64 * 1024);

    const auto deadline = std::chrono::steady_clock::now() + 15s;
    while (!torrent.status().is_seeding || session.listen_port() != port)
    {
        if (std::chrono::steady_clock::now() >= deadline)
            throw std::runtime_error("Seeder did not finish checking the fixture or bind the requested port");
        std::this_thread::sleep_for(100ms);
    }
    std::signal(SIGINT, stop);
    std::signal(SIGTERM, stop);
    std::cout << R"({"event":"seeder_ready","name":")" << name << R"(","size_bytes":)" << size
              << R"(,"info_hash":")" << hash << R"(","magnet":"magnet:?xt=urn:btih:)" << hash
              << "&x.pe=10.0.2.2:" << port << R"("})" << std::endl;

    std::int64_t uploaded = 0;
    while (!stopping)
    {
        const auto status = torrent.status();
        if (status.errc)
            throw std::runtime_error("The isolated torrent reported an error");
        if (status.total_payload_upload > uploaded)
        {
            uploaded = status.total_payload_upload;
            std::cout << R"({"event":"peer_upload","payload_bytes":)" << uploaded
                      << R"(,"peers":)" << status.num_peers << "}" << std::endl;
        }
        std::this_thread::sleep_for(250ms);
    }
}
catch (const std::exception &)
{
    std::cerr << "Could not prepare or serve the owned BitTorrent fixture" << std::endl;
    return 1;
}
