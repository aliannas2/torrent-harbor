// SPDX-License-Identifier: GPL-3.0-or-later
// Lifecycle JNI bridge v1 for the genuine qBittorrent core (docs/NATIVE-BRIDGE.md).
//
// The Java side (EngineService, :engine process) loads libQt6Core first, so Qt's own JNI_OnLoad
// initialises QtAndroidPrivate with the service and class loader it was given, then loads this
// library. start() validates its inputs and hands them to exactly one Qt owner thread, which
// enters the patched qBittorrent main (qbtAndroidMain). There is one Qt lifetime per process.
// No C++ exception crosses JNI; no parameter, path, credential or upstream message is logged.

#include "qbtandroidhooks.h"

#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include <QByteArray>
#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJniEnvironment>
#include <QList>
#include <QMetaObject>
#include <QSaveFile>
#include <QSettings>
#include <QSqlDatabase>
#include <QSslCertificate>
#include <QSslConfiguration>
#include <QSslSocket>
#include <QString>
#include <QStringList>

#include "base/preferences.h"
#include "base/utils/password.h"

int qbtAndroidMain(int argc, char *argv[]);

namespace
{
    enum State : int { Stopped = 0, Starting = 1, Running = 2, Stopping = 3, Failed = 4 };
    constexpr const char *STATE_NAMES[] = {"STOPPED", "STARTING", "RUNNING", "STOPPING", "FAILED"};
    constexpr const char LOG_TAG[] = "QbtEngine";
    constexpr const char BRIDGE_CLASS[] = "org/qbittorrent/android/engine/NativeBridge";

    struct ErrorText { const char *code; const char *text; };
    // Fixed explanations only; never upstream text, paths, inputs or credentials.
    constexpr ErrorText ERRORS[] = {
        {"INVALID_PATH", "engine directories were rejected"},
        {"INVALID_CONFIG", "engine configuration was rejected"},
        {"INVALID_CREDENTIAL", "session credential was rejected"},
        {"ALREADY_STARTED", "engine is already started in this process"},
        {"PROCESS_RESTART_REQUIRED", "a fresh engine process is required"},
        {"JNI_INIT", "native bridge initialisation failed"},
        {"QT_INIT", "Qt runtime or plugin initialisation failed"},
        {"CA_INIT", "system trust store is unavailable"},
        {"BIND_FAILED", "WebUI listener could not bind"},
        {"CORE_START", "qBittorrent core failed to start"},
        {"CORE_EXIT", "qBittorrent core exited unexpectedly"},
    };

    std::atomic<int> g_state {Stopped};
    std::atomic<bool> g_consumed {false};
    std::atomic<bool> g_jniReady {false};
    std::atomic<int> g_seq {0};
    std::chrono::steady_clock::time_point g_loadedAt = std::chrono::steady_clock::now();

    std::mutex g_mutex;             // guards the block below
    std::string g_error;            // "CODE: explanation", first error of this lifetime
    QCoreApplication *g_app = nullptr;
    bool g_stopRequested = false;
    bool g_quitting = false;

    // Written by start() before the owner thread exists, then used only on that thread.
    QString g_profileRoot;
    QString g_libDir;
    QByteArray g_password;
    QByteArray g_passwordHash;

    long long elapsedMs()
    {
        return std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - g_loadedAt).count();
    }

    // One compact JSON object (schema 1). Only fixed tokens and integers are interpolated.
    void logEvent(const char *event, int state, const char *reason, const char *extra = "")
    {
        char line[512];
        std::snprintf(line, sizeof(line),
                      R"({"schema":1,"event":"%s","component":"native","pid":%d,"generation":1,)"
                      R"("seq":%d,"elapsed_ms":%lld,"state":"%s","reason":"%s","resumable":false%s})",
                      event, static_cast<int>(getpid()), ++g_seq, elapsedMs(),
                      STATE_NAMES[std::clamp(state, 0, 4)], reason, extra);
        __android_log_write(ANDROID_LOG_INFO, LOG_TAG, line);
    }

    const char *errorText(const char *code)
    {
        for (const ErrorText &e : ERRORS)
            if (std::strcmp(e.code, code) == 0)
                return e.text;
        return "unknown failure";
    }

    // Caller holds g_mutex. The first error of a lifetime wins.
    void setErrorLocked(const char *code)
    {
        if (g_error.empty())
            g_error = std::string(code) + ": " + errorText(code);
    }

    void setError(const char *code)
    {
        const std::lock_guard lock {g_mutex};
        setErrorLocked(code);
    }

    void setState(const int state, const char *reason = "NONE")
    {
        g_state.store(state);
        logEvent("engine_state", state, reason);
    }

    void discardQtMessages(QtMsgType, const QMessageLogContext &, const QString &)
    {
        // Upstream/Qt messages may contain paths, addresses or torrent data; they never reach
        // Logcat. qBittorrent keeps its own private file log inside the profile.
    }

    void queueExit(const int code)
    {
        // Same handler as SIGTERM and app/shutdown: QCoreApplication::exit on the Qt thread.
        const std::lock_guard lock {g_mutex};
        if (g_app && !g_quitting)
            QMetaObject::invokeMethod(g_app, [code] { QCoreApplication::exit(code); }, Qt::QueuedConnection);
    }

    void onApplicationDestroyed()
    {
        const std::lock_guard lock {g_mutex};
        g_app = nullptr;
        g_quitting = true;
    }

    void wipe(QByteArray &bytes)
    {
        if (!bytes.isEmpty())
            std::fill(bytes.data(), bytes.data() + bytes.size(), '\0');
        bytes.clear();
    }

    // --- Validation ------------------------------------------------------------------------

    bool copyJavaString(JNIEnv *env, jstring value, QString &out)
    {
        if (!value)
            return false;
        const jsize length = env->GetStringLength(value);
        const jchar *chars = env->GetStringChars(value, nullptr);
        if (!chars)
        {
            env->ExceptionClear();
            return false;
        }
        struct Release
        {
            JNIEnv *env; jstring value; const jchar *chars;
            ~Release() { env->ReleaseStringChars(value, chars); }
        } release {env, value, chars};
        const QStringView view {reinterpret_cast<const char16_t *>(chars), length};
        if (!view.isValidUtf16() || view.contains(QChar(u'\0')))
            return false;
        out = view.toString();
        return true;
    }

    bool isPrivateDirectory(const QString &path)
    {
        if (path.isEmpty() || !path.startsWith(u'/') || (path.size() > 1 && path.endsWith(u'/')))
            return false;
        const QFileInfo info {path};
        if (!info.isDir() || (info.canonicalFilePath() != path))  // rejects symlinks and ..
            return false;
        struct stat st {};
        if (::stat(QFile::encodeName(path).constData(), &st) != 0)
            return false;
        // Owned by this app's UID and not group/world writable.
        return (st.st_uid == ::geteuid()) && ((st.st_mode & (S_IWGRP | S_IWOTH)) == 0);
    }

    bool overlaps(const QString &a, const QString &b)
    {
        return (a == b) || a.startsWith(b + u'/') || b.startsWith(a + u'/');
    }

    bool isSessionCredential(const QString &value)
    {
        return (value.size() == 32) && std::ranges::all_of(value, [](const QChar c)
        {
            return ((c >= u'A') && (c <= u'Z')) || ((c >= u'a') && (c <= u'z'))
                || ((c >= u'0') && (c <= u'9')) || (c == u'-') || (c == u'_');
        });
    }

    // --- Trust store -----------------------------------------------------------------------

    // Qt's OpenSSL backend reads the Android system store through QtNative.getSSLCertificates.
    // libtorrent's tracker/web-seed TLS uses OpenSSL default verify paths; give it the same
    // anchors through a private, freshly written PEM bundle (SSL_CERT_FILE). Fails closed.
    int exportSystemCa()
    {
        const QList<QSslCertificate> anchors = QSslConfiguration::systemCaCertificates();
        QByteArray pem;
        int count = 0;
        for (const QSslCertificate &cert : anchors)
        {
            if (cert.isNull())
                continue;
            pem += cert.toPem();
            ++count;
        }
        if (count == 0)
            return 0;
        const QString dir = g_profileRoot + u"/android-ca";
        if (!QDir().mkpath(dir) || (::chmod(QFile::encodeName(dir).constData(), 0700) != 0))
            return 0;
        const QString file = dir + u"/system-ca.pem";
        QSaveFile out {file};
        if (!out.open(QIODevice::WriteOnly) || (out.write(pem) != pem.size()) || !out.commit())
            return 0;
        ::setenv("SSL_CERT_FILE", QFile::encodeName(file).constData(), 1);
        ::unsetenv("SSL_CERT_DIR");
        return count;
    }

    // --- Owner thread ------------------------------------------------------------------------

    void finish(const int exitCode, const bool entered)
    {
        std::string error;
        bool stopRequested = false;
        {
            const std::lock_guard lock {g_mutex};
            stopRequested = g_stopRequested;
            if (!stopRequested && g_error.empty() && (exitCode != EXIT_SUCCESS))
                setErrorLocked(entered ? "CORE_EXIT" : "CORE_START");
            error = g_error;
        }
        const bool saved = entered && (exitCode == EXIT_SUCCESS) && error.empty();
        char extra[96];
        std::snprintf(extra, sizeof(extra), R"(,"exit_code":%d,"saved":%s)", exitCode, saved ? "true" : "false");
        if (stopRequested || error.empty())
        {
            setState(Stopped, stopRequested ? "STOP_REQUESTED" : "CORE_EXIT");
            logEvent("engine_stopped", Stopped, stopRequested ? "STOP_REQUESTED" : "CORE_EXIT", extra);
        }
        else
        {
            const std::string code = error.substr(0, error.find(':'));
            char errorExtra[96];
            std::snprintf(errorExtra, sizeof(errorExtra), R"(,"error_code":"%s")", code.c_str());
            logEvent("engine_error", Failed, code.c_str(), errorExtra);
            setState(Failed, code.c_str());
            logEvent("engine_stopped", Failed, code.c_str(), extra);
        }
    }

    void ownerMain()
    {
        int exitCode = EXIT_FAILURE;
        bool entered = false;
        try
        {
            qInstallMessageHandler(discardQtMessages);
            // Plugins are packaged extracted next to this library (libplugins_<type>_*.so).
            QCoreApplication::setLibraryPaths({g_libDir});

            std::vector<std::string> args {"qbittorrent-nox", "--profile=" + g_profileRoot.toStdString()};
            std::vector<char *> argv;
            for (std::string &arg : args)
                argv.push_back(arg.data());
            argv.push_back(nullptr);

            bool cancelled = false;
            {
                const std::lock_guard lock {g_mutex};
                cancelled = g_stopRequested;
            }
            if (!cancelled)
            {
                entered = true;
                exitCode = qbtAndroidMain(static_cast<int>(args.size()), argv.data());
            }
        }
        catch (...)
        {
            setError("CORE_START");
        }
        wipe(g_password);
        wipe(g_passwordHash);
        finish(exitCode, entered);
    }

    // --- JNI entry points ---------------------------------------------------------------------

    jboolean JNICALL nativeStart(JNIEnv *env, jobject, jstring configDir, jstring dataDir, jstring password,
                                 jstring privateDir, jstring filesDir, jstring externalFilesDir,
                                 jstring publicDownloadsDir)
    {
        try
        {
            if (g_consumed.exchange(true))
            {
                const int state = g_state.load();
                const bool active = (state == Starting) || (state == Running) || (state == Stopping);
                const std::lock_guard lock {g_mutex};
                // A duplicate never changes the active lifetime's state.
                setErrorLocked(active ? "ALREADY_STARTED" : "PROCESS_RESTART_REQUIRED");
                return JNI_FALSE;
            }
            const auto reject = [](const char *code)
            {
                setError(code);
                setState(Failed, code);
                return JNI_FALSE;
            };
            if (!g_jniReady.load())
                return reject("JNI_INIT");

            QString profile, downloads, secret, privateRoot, filesRoot, externalRoot, publicRoot;
            if (!copyJavaString(env, configDir, profile) || !copyJavaString(env, dataDir, downloads)
                    || !copyJavaString(env, privateDir, privateRoot) || !copyJavaString(env, filesDir, filesRoot)
                    || !copyJavaString(env, externalFilesDir, externalRoot)
                    || !copyJavaString(env, publicDownloadsDir, publicRoot))
                return reject("INVALID_PATH");
            if (!copyJavaString(env, password, secret) || !isSessionCredential(secret))
                return reject("INVALID_CREDENTIAL");
            const bool internal = downloads == filesRoot + u"/downloads";
            const bool external = !externalRoot.isEmpty() && downloads == externalRoot + u"/downloads";
            const bool publicDownloads = !publicRoot.isEmpty() && downloads == publicRoot;
            const QFileInfo downloadInfo {downloads};
            if (profile != privateRoot + u"/engine" || !isPrivateDirectory(profile)
                    || (!internal && !external && !publicDownloads) || (internal && !isPrivateDirectory(downloads))
                    || overlaps(profile, downloads) || !downloadInfo.isDir()
                    || downloadInfo.canonicalFilePath() != downloads
                    || ::access(QFile::encodeName(downloads).constData(), W_OK | X_OK) != 0)
                return reject("INVALID_PATH");
            const QString configPath = profile + u"/qBittorrent/config/qBittorrent.conf";
            const QFileInfo config {configPath};
            if (!config.isFile() || config.canonicalFilePath() != configPath
                    || !isPrivateDirectory(profile + u"/qBittorrent/config")
                    || !isPrivateDirectory(profile + u"/qBittorrent/data"))
                return reject("INVALID_CONFIG");
            const QSettings settings {configPath, QSettings::IniFormat};
            if (settings.value(QStringLiteral("BitTorrent/Session/DefaultSavePath")).toString() != downloads)
                return reject("INVALID_CONFIG");

            g_profileRoot = profile;
            g_password = secret.toUtf8();
            std::fill(secret.begin(), secret.end(), QChar(u'\0'));

            int expected = Stopped;
            if (!g_state.compare_exchange_strong(expected, Starting))
                return reject("ALREADY_STARTED");
            logEvent("engine_start_accepted", Starting, "NONE");
            logEvent("engine_state", Starting, "NONE");
            std::thread(ownerMain).detach();
            return JNI_TRUE;
        }
        catch (...)
        {
            setError("CORE_START");
            g_state.store(Failed);
            return JNI_FALSE;
        }
    }

    void JNICALL nativeRequestStop(JNIEnv *, jobject)
    {
        try
        {
            const std::lock_guard lock {g_mutex};
            const int state = g_state.load();
            if (g_stopRequested || (state == Stopped) || (state == Failed))
                return;
            g_stopRequested = true;
            logEvent("engine_stop_requested", state, "NONE");
            if (g_app && !g_quitting)
                QMetaObject::invokeMethod(g_app, [] { QCoreApplication::exit(EXIT_SUCCESS); }, Qt::QueuedConnection);
            if ((state == Starting) || (state == Running))
                setState(Stopping, "STOP_REQUESTED");
        }
        catch (...)
        {
        }
    }

    jint JNICALL nativeState(JNIEnv *, jobject)
    {
        return g_state.load();
    }

    jstring JNICALL nativeLastError(JNIEnv *env, jobject)
    {
        try
        {
            std::string error;
            {
                const std::lock_guard lock {g_mutex};
                error = g_error.substr(0, 512);
            }
            if (error.empty())
                return nullptr;
            jstring result = env->NewStringUTF(error.c_str());  // ASCII only
            if (!result)
                env->ExceptionClear();
            return result;
        }
        catch (...)
        {
            return nullptr;
        }
    }
}

// --- Hooks from the patched qBittorrent sources (Qt owner thread) -----------------------------

bool QbtAndroid::applicationCreated(QCoreApplication *app)
{
    {
        const std::lock_guard lock {g_mutex};
        if (g_stopRequested)
            return false;  // STARTING cancellation before the event loop
        g_app = app;
    }
    qAddPostRoutine(onApplicationDestroyed);
    QObject::connect(app, &QCoreApplication::aboutToQuit, app, []
    {
        const std::lock_guard lock {g_mutex};
        g_quitting = true;
        g_app = nullptr;
        const int state = g_state.load();
        if ((state == Starting) || (state == Running))
            setState(Stopping, g_stopRequested ? "STOP_REQUESTED" : "CORE_EXIT");
    });

    if (!QSslSocket::supportsSsl() || (QSslSocket::activeBackend() != u"openssl")
        || !QSqlDatabase::isDriverAvailable(QStringLiteral("QSQLITE")))
    {
        setError("QT_INIT");
        return false;
    }
    const int anchors = exportSystemCa();
    if (anchors == 0)
    {
        setError("CA_INIT");
        return false;
    }
    char extra[64];
    std::snprintf(extra, sizeof(extra), R"(,"ca_anchors":%d)", anchors);
    logEvent("engine_tls_ready", g_state.load(), "NONE", extra);

    g_passwordHash = Utils::Password::PBKDF2::generate(g_password);
    wipe(g_password);
    if (g_passwordHash.isEmpty())
    {
        setError("INVALID_CREDENTIAL");
        return false;
    }
    return true;
}

void QbtAndroid::networkSessionCreated(const bool policyHold, const bool sessionPaused)
{
    char extra[96];
    std::snprintf(extra, sizeof(extra), R"(,"policy_hold":%s,"session_paused":%s)",
                  policyHold ? "true" : "false", sessionPaused ? "true" : "false");
    logEvent("engine_session_created", g_state.load(), "NONE", extra);
}

void QbtAndroid::networkSessionRestored(const bool policyHold, const bool sessionPaused,
                                      const std::ptrdiff_t torrentCount)
{
    char extra[96];
    std::snprintf(extra, sizeof(extra), R"(,"policy_hold":%s,"session_paused":%s,"torrent_count":%td)",
                  policyHold ? "true" : "false", sessionPaused ? "true" : "false", torrentCount);
    logEvent("engine_session_restored", g_state.load(), "NONE", extra);
}

void QbtAndroid::networkSessionResumed(const bool byNetworkPolicy, const bool sessionPaused)
{
    char extra[96];
    std::snprintf(extra, sizeof(extra), R"(,"by_network_policy":%s,"session_paused":%s)",
                  byNetworkPolicy ? "true" : "false", sessionPaused ? "true" : "false");
    logEvent("engine_session_resumed", g_state.load(), "NONE", extra);
}

bool QbtAndroid::prepareWebUI()
{
    {
        const std::lock_guard lock {g_mutex};
        if (g_stopRequested)
            return false;
    }
    Preferences *const pref = Preferences::instance();
    const QString username = pref->getWebUIUsername();
    const bool usernameOk = (username.size() == 16) && std::ranges::all_of(username, [](const QChar c)
    {
        return (c.isLetterOrNumber() && (c.unicode() < 128)) || (c == u'-') || (c == u'_');
    });
    const quint16 port = pref->getWebUIPort();
    const bool policyOk = pref->isWebUIEnabled() && (pref->getWebUIAddress() == u"127.0.0.1")
        && (port >= 1024) && pref->isWebUILocalAuthEnabled()
        && !pref->isWebUIAuthSubnetWhitelistEnabled() && pref->isWebUICSRFProtectionEnabled()
        && pref->isWebUIHostHeaderValidationEnabled() && (pref->getServerDomains() == u"127.0.0.1")
        && !pref->useUPnPForWebUIPort() && !pref->isAltWebUIEnabled()
        && !pref->isWebUIReverseProxySupportEnabled() && !pref->isWebUIHttpsEnabled()
        && !pref->isWebUICustomHTTPHeadersEnabled() && usernameOk;
    if (!policyOk || g_passwordHash.isEmpty())
    {
        setError("INVALID_CONFIG");
        queueExit(EXIT_FAILURE);
        return false;
    }
    // Replaces any stored hash; a previous session's password never authenticates again.
    pref->setWebUIPassword(g_passwordHash);
    wipe(g_passwordHash);
    return true;
}

void QbtAndroid::webUIStarted(const bool listening)
{
    if (!listening)
    {
        setError("BIND_FAILED");
        queueExit(EXIT_FAILURE);
        return;
    }
    const std::lock_guard lock {g_mutex};
    if (!g_stopRequested && !g_quitting && (g_state.load() == Starting))
        setState(Running);
}

// --- Library entry ---------------------------------------------------------------------------

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *)
{
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK)
        return JNI_ERR;
    jclass bridge = env->FindClass(BRIDGE_CLASS);
    if (!bridge)
    {
        env->ExceptionClear();
        return JNI_ERR;
    }
    static const JNINativeMethod methods[] = {
        {"startNative", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z", reinterpret_cast<void *>(nativeStart)},
        {"requestStop", "()V", reinterpret_cast<void *>(nativeRequestStop)},
        {"state", "()I", reinterpret_cast<void *>(nativeState)},
        {"lastError", "()Ljava/lang/String;", reinterpret_cast<void *>(nativeLastError)},
    };
    const jint registered = env->RegisterNatives(bridge, methods, std::size(methods));
    env->DeleteLocalRef(bridge);
    if (registered != JNI_OK)
    {
        env->ExceptionClear();
        return JNI_ERR;
    }
    // Qt Core must have been loaded (System.loadLibrary) first so its JNI_OnLoad ran initJNI.
    Dl_info info {};
    if ((dladdr(reinterpret_cast<void *>(&JNI_OnLoad), &info) != 0) && info.dli_fname)
        g_libDir = QFileInfo(QFile::decodeName(info.dli_fname)).absolutePath();
    g_jniReady.store((QJniEnvironment::javaVM() == vm) && !g_libDir.isEmpty());
    return JNI_VERSION_1_6;
}
