# Mac host preparation

Observed 2026-11-15: Apple Silicon host, Android SDK at `~/Library/Android/sdk`, SDK platforms/build tools 34 and 35 present. No NDK or SDK CMake installation was found; `cmake` and `ninja` are not on PATH. Docker CLI is present; daemon availability was not checked.

The system `/usr/bin/java` launcher cannot locate a registered JDK. Homebrew JDKs 21 and 25 are installed. For a future Android Gradle build, a shell can select JDK 21 explicitly:

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
java -version
```

No shell configuration was changed. Choose the Android Gradle Plugin and Gradle versions before finalizing the JDK requirement. Select the NDK/CMake/SDK versions after reviewing the native baseline; do not install arbitrary latest toolchains as a substitute for compatible versions.

Repository bootstrap requires Git and Python 3 only. It does not need a JDK, NDK, Docker daemon, or connected phone. Build prerequisites and a repeatable Android build are subsequent implementation work.
