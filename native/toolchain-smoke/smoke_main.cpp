// SPDX-License-Identifier: GPL-3.0-or-later
extern "C" int qbt_toolchain_smoke(int value);

int main()
{
    return qbt_toolchain_smoke(-1) == -1 && qbt_toolchain_smoke(1234) == 4 ? 0 : 1;
}
