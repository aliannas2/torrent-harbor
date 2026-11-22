// SPDX-License-Identifier: GPL-3.0-or-later
#include <android/log.h>
#include <stdexcept>
#include <string>
#include <typeinfo>

extern "C" __attribute__((visibility("default"))) int qbt_toolchain_smoke(int value)
{
    try {
        if (value < 0)
            throw std::invalid_argument("negative");
        return static_cast<int>(std::to_string(value).size());
    } catch (const std::exception &error) {
        __android_log_print(ANDROID_LOG_INFO, "QbtSmoke", "%s: %s", typeid(error).name(), error.what());
        return -1;
    }
}
