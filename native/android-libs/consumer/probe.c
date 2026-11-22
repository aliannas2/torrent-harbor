// SPDX-License-Identifier: GPL-3.0-or-later
// Link probe: references zlib, libcrypto and libssl symbols from the staged prefix.
#include <string.h>
#include <openssl/evp.h>
#include <openssl/opensslv.h>
#include <openssl/ssl.h>
#include <zlib.h>

// The NDK sysroot ships zlib 1.3.0.1 headers; fail if they shadow the staged 1.3.1 headers.
#if ZLIB_VERNUM != 0x1310
#error "zlib.h is not the staged zlib 1.3.1 header"
#endif
#if OPENSSL_VERSION_NUMBER != 0x30500090L
#error "opensslv.h is not the staged OpenSSL 3.5.9 header"
#endif

__attribute__((visibility("default"))) int qbt_android_libs_probe(void)
{
    static const unsigned char text[] = "qBittorrent Android library probe";
    unsigned char packed[128], unpacked[128], digest[EVP_MAX_MD_SIZE];
    uLongf packed_len = sizeof(packed), unpacked_len = sizeof(unpacked);
    unsigned int digest_len = 0;
    if (strcmp(zlibVersion(), ZLIB_VERSION) != 0
        || compress2(packed, &packed_len, text, sizeof(text), Z_BEST_COMPRESSION) != Z_OK
        || uncompress(unpacked, &unpacked_len, packed, packed_len) != Z_OK
        || unpacked_len != sizeof(text) || memcmp(unpacked, text, sizeof(text)) != 0)
        return 1;
    if (OpenSSL_version_num() != OPENSSL_VERSION_NUMBER
        || !EVP_Digest(text, sizeof(text), digest, &digest_len, EVP_sha256(), NULL)
        || digest_len != 32)
        return 2;
    if (!OPENSSL_init_ssl(0, NULL))
        return 3;
    SSL_CTX *ctx = SSL_CTX_new(TLS_client_method());
    if (!ctx)
        return 4;
    SSL_CTX_set_verify(ctx, SSL_VERIFY_PEER, NULL);
    SSL_CTX_free(ctx);
    return 0;
}
