// SPDX-License-Identifier: GPL-3.0-or-later
#include <cstdio>

extern "C" const char *qbt_android_libtorrent_probe();

int main()
{
    std::puts(qbt_android_libtorrent_probe());
    return 0;
}
