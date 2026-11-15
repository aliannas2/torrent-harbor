#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Source in the current shell; does not edit profiles or register a system JVM.
export JAVA_HOME="${QBT_JDK_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export ANDROID_HOME="${QBT_SDK_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/20.0/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
# Java's default network route failed on this host; IPv4 was verified with TLS intact.
export JAVA_OPTS="${JAVA_OPTS:-} -Djava.net.preferIPv4Stack=true"
export GRADLE_OPTS="${GRADLE_OPTS:-} -Djava.net.preferIPv4Stack=true"
