// SPDX-License-Identifier: GPL-3.0-or-later
// Compile/link probe for the installed libtorrent package. The static_asserts pin the headers
// the compiler actually resolved; the calls force references into libtorrent-rasterbar.so.
#include <string>

#include <boost/version.hpp>
#include <openssl/opensslv.h>
#include <openssl/crypto.h>

#include <libtorrent/add_torrent_params.hpp>
#include <libtorrent/hasher.hpp>
#include <libtorrent/magnet_uri.hpp>
#include <libtorrent/session_params.hpp>
#include <libtorrent/settings_pack.hpp>
#include <libtorrent/version.hpp>

static_assert(LIBTORRENT_VERSION_NUM == 20014, "libtorrent headers are not 2.0.14");
static_assert(BOOST_VERSION == 108800, "Boost headers are not 1.88.0");
static_assert(OPENSSL_VERSION_NUMBER == 0x30500090L, "OpenSSL headers are not 3.5.9");
#if !defined(TORRENT_USE_OPENSSL) || !defined(TORRENT_SSL_PEERS)
#error "libtorrent package does not export the OpenSSL backend"
#endif
#if defined(TORRENT_DISABLE_ENCRYPTION) || defined(TORRENT_USE_GNUTLS)
#error "libtorrent package was built without encryption or with GnuTLS"
#endif
#if !defined(TORRENT_LINKING_SHARED) || !defined(TORRENT_NO_DEPRECATE)
#error "libtorrent package does not describe the shared, non-deprecated build"
#endif

extern "C" const char *qbt_android_libtorrent_probe()
{
    namespace lt = libtorrent;
    static std::string result;
    lt::settings_pack pack;
    pack.set_int(lt::settings_pack::out_enc_policy, lt::settings_pack::pe_forced);
    pack.set_int(lt::settings_pack::in_enc_policy, lt::settings_pack::pe_forced);
    pack.set_bool(lt::settings_pack::enable_dht, false);
    lt::session_params params(pack);
    lt::error_code ec;
    lt::add_torrent_params atp = lt::parse_magnet_uri(
        "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=probe", ec);
    lt::sha1_hash digest = lt::hasher("abc", 3).final();
    std::string hex;
    for (unsigned char byte : digest)
    {
        hex += "0123456789abcdef"[byte >> 4];
        hex += "0123456789abcdef"[byte & 0xf];
    }
    result = std::string(lt::version()) + " " + atp.name + " " + hex + " "
        + std::to_string(params.settings.get_int(lt::settings_pack::out_enc_policy)) + " "
        + OpenSSL_version(OPENSSL_VERSION);
    return result.c_str();
}
