// SPDX-License-Identifier: GPL-3.0-or-later
// Link probe for the target Qt prefix. Uses the same private config header as qBittorrent
// (src/base/utils/compare.h) and one public API from each required Qt module, zlib and OpenSSL.
#include <QtCore/private/qconfig_p.h>
#include <QtCore/private/qtcore-config_p.h>
#include <QtCore/QByteArray>
#include <QtCore/QString>
#include <QtNetwork/QSslSocket>
#include <QtSql/QSqlDatabase>
#include <QtXml/QDomDocument>
#include <openssl/crypto.h>
#include <openssl/ssl.h>
#include <zlib.h>

#if !QT_CONFIG(system_zlib)
#error "target Qt must use the staged system zlib"
#endif

extern "C" __attribute__((visibility("default"))) const char *qbt_android_qt_probe()
{
    static QByteArray summary;
    QDomDocument doc;
    doc.setContent(QStringLiteral("<probe/>"));
    summary = QStringLiteral("qt=%1 tls=%2 ssl=%3 sqlite=%4 xml=%5 zlib=%6 openssl=%7 method=%8")
                  .arg(QString::fromLatin1(qVersion()),
                       QSslSocket::activeBackend(),
                       QSslSocket::sslLibraryBuildVersionString(),
                       QString::number(QSqlDatabase::isDriverAvailable(QStringLiteral("QSQLITE"))),
                       doc.documentElement().tagName(),
                       QString::fromLatin1(zlibVersion()),
                       QString::fromLatin1(OpenSSL_version(OPENSSL_VERSION)),
                       QString::number(TLS_method() != nullptr))
                  .toUtf8();
    return summary.constData();
}
