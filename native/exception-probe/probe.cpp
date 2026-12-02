// SPDX-License-Identifier: GPL-3.0-or-later
// Exception-boundary probe. Linked like libqbtengine.so (same libtorrent, libc++_shared and
// version script) and loaded with dlopen like System.loadLibrary. Each case makes libtorrent
// throw from its own code and reports whether this library's `catch (const lt::system_error &)`
// matched, as the upstream qBittorrent catch sites expect.
#include <cstdio>
#include <stdexcept>
#include <string>

#include <libtorrent/add_torrent_params.hpp>
#include <libtorrent/error_code.hpp>
#include <libtorrent/load_torrent.hpp>
#include <libtorrent/socket.hpp>
#include <libtorrent/torrent_handle.hpp>
#include <libtorrent/write_resume_data.hpp>

namespace
{
    template <typename Fn>
    const char *classify(Fn &&fn, std::string &what)
    {
        try
        {
            try
            {
                fn();
                return "no_throw";
            }
            catch (const lt::system_error &err)
            {
                what = err.what();
                return "caught_by_type";
            }
        }
        catch (const std::runtime_error &err)
        {
            what = err.what();
            return "missed_type_caught_base";
        }
        catch (...)
        {
            return "missed_all";
        }
    }

    int report(const char *name, const char *upstreamSites, const char *result, const std::string &what)
    {
        std::string escaped;
        for (const char c : what)
        {
            if (c == '"' || c == '\\')
                escaped += '\\';
            escaped += (static_cast<unsigned char>(c) < 0x20) ? ' ' : c;
        }
        std::printf("{\"case\":\"%s\",\"sites\":\"%s\",\"result\":\"%s\",\"what\":\"%s\"}\n",
                    name, upstreamSites, result, escaped.c_str());
        return std::string(result) == "caught_by_type" ? 0 : 1;
    }
}

// Named JNI_OnLoad so the engine's exports.map applies unchanged. `reserved` carries a
// writable directory for the corrupt-file case. Returns the number of cases not caught by type.
extern "C" int JNI_OnLoad(void *, void *reserved)
{
    const std::string dir = reserved ? static_cast<const char *>(reserved) : ".";
    const std::string corruptPath = dir + "/corrupt.torrent";
    if (FILE *file = std::fopen(corruptPath.c_str(), "wb"))
    {
        std::fputs("d4:infod4:name3:bad", file); // truncated bencode
        std::fclose(file);
    }

    int failures = 0;
    std::string what;

    what.clear();
    failures += report("load_torrent_buffer", "torrentdescriptor.cpp:136",
                       classify([] {
                           const char data[] = "<html>not a torrent</html>";
                           lt::load_torrent_buffer(lt::span<const char>(data, sizeof(data) - 1));
                       }, what), what);

    what.clear();
    failures += report("load_torrent_file", "torrentdescriptor.cpp:153",
                       classify([&] { lt::load_torrent_file(corruptPath); }, what), what);

    what.clear();
    failures += report("write_torrent_file", "torrentdescriptor.cpp:197,217 torrentimpl.cpp:2875",
                       classify([] { lt::write_torrent_file(lt::add_torrent_params {}); }, what), what);

    what.clear();
    failures += report("connect_peer", "torrentimpl.cpp:860",
                       classify([] {
                           const lt::torrent_handle detached;
                           detached.connect_peer(lt::tcp::endpoint(lt::make_address_v4("192.0.2.1"), 6881));
                       }, what), what);

    std::remove(corruptPath.c_str());
    return failures;
}
