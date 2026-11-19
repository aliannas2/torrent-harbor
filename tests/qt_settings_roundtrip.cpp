// SPDX-License-Identifier: GPL-3.0-or-later
// Host-only Qt parser check. Input MUST be the JVM EngineConfigWriter test output in build/.
#include <QtCore/QCoreApplication>
#include <QtCore/QSettings>
#include <QtCore/QFileInfo>
#include <QtCore/QString>
#include <cstdio>
#include <cstdlib>

int main(int argc, char **argv)
{
    QCoreApplication app(argc, argv);
    if (argc != 2) return 2;
    QSettings settings(QString::fromLocal8Bit(argv[1]), QSettings::IniFormat);
    const auto require = [](bool condition) { if (!condition) { std::fputs("QSettings assertion failed\n", stderr); std::exit(1); } };
    require(settings.value("WebUI/Address").toString() == "127.0.0.1");
    require(settings.value("WebUI/Port").toInt() == 54321);
    require(settings.value("WebUI/Username").toString() == QString(16, 'a'));
    for (const auto *key : {"Enabled", "LocalHostAuth", "CSRFProtection", "HostHeaderValidation"})
        require(settings.value(QString("WebUI/") + key).toBool());
    for (const auto *key : {"AuthSubnetWhitelistEnabled", "UseUPnP", "AlternativeUIEnabled", "ReverseProxySupportEnabled", "CustomHTTPHeadersEnabled", "HTTPS/Enabled"})
        require(!settings.value(QString("WebUI/") + key, true).toBool());
    require(settings.value("WebUI/ServerDomains").toString() == "127.0.0.1");
    require(settings.value("WebUI/APIKey").toByteArray() == "opaque");
    require(settings.value("BitTorrent/Session/DefaultSavePath").toString().endsWith("/downloads"));
    require(!settings.value("BitTorrent/Session/TempPathEnabled", true).toBool());
    require(!settings.contains("Preferences/WebUI/Address"));
    // Force Qt to write the parsed settings back and verify a second parser sees the same keys.
    settings.setValue("RoundTrip/Checked", true);
    settings.sync();
    require(settings.status() == QSettings::NoError);
    QSettings second(QString::fromLocal8Bit(argv[1]), QSettings::IniFormat);
    require(second.value("WebUI/Address").toString() == "127.0.0.1");
    require(second.value("BitTorrent/Session/DefaultSavePath").toString().endsWith("/downloads"));
    require(second.value("RoundTrip/Checked").toBool());
    std::puts("QSettings INI round-trip passed (host Qt only)");
}
