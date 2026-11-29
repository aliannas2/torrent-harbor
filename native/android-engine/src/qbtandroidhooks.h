// SPDX-License-Identifier: GPL-3.0-or-later
// Hooks called from patched qBittorrent sources (native/patches/qbittorrent/0001-*.patch) on the
// Qt owner thread. Implemented by bridge.cpp. See docs/NATIVE-BRIDGE.md.
#pragma once

#include <cstddef>

class QCoreApplication;

namespace QbtAndroid
{
    // After Application construction, before command-line processing and exec(). Registers the
    // application for stop requests, checks Qt plugins and the system trust store, and derives
    // this session's WebUI password hash. false: main() returns EXIT_FAILURE.
    bool applicationCreated(QCoreApplication *app);

    void networkSessionCreated(bool policyHold, bool sessionPaused);
    void networkSessionRestored(bool policyHold, bool sessionPaused, std::ptrdiff_t torrentCount);
    void networkSessionResumed(bool byNetworkPolicy, bool sessionPaused);

    // Immediately before the WebUI is constructed (after session restore). Revalidates the
    // loopback/auth policy from the loaded preferences and installs the session password hash.
    // false: no WebUI is created and shutdown has been queued.
    bool prepareWebUI();

    // Reports whether the WebUI listener bound. Native RUNNING is published only here.
    void webUIStarted(bool listening);
}
