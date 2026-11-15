#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Requires separately reviewed/pinned host dependencies. Does not install them or launch an engine.
set -euo pipefail
QBT_FIXTURE_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$QBT_FIXTURE_ROOT"
QBT_FIXTURE_PYTHON="${QBT_HOST_PYTHON:-/opt/homebrew/bin/python3}"
QBT_FIXTURE_CMAKE=/opt/homebrew/opt/cmake/bin/cmake
QBT_FIXTURE_OUT="$QBT_FIXTURE_ROOT/build/host-fixtures"
mkdir -p "$QBT_FIXTURE_OUT"
"$QBT_FIXTURE_PYTHON" - <<'PY'
import hashlib, json, subprocess
from pathlib import Path
r=Path.cwd(); lock=json.loads((r/'sources/host-fixture-lock.json').read_text())
for name, command in [('cmake',['/opt/homebrew/opt/cmake/bin/cmake','--version']),
                      ('ninja',['/opt/homebrew/opt/ninja/bin/ninja','--version']),
                      ('qtbase',['/opt/homebrew/opt/qtbase/bin/qmake','-query','QT_VERSION'])]:
    actual=subprocess.check_output(command,text=True).splitlines()[0]
    expected=lock['homebrew'][name]['version']
    if actual != (f'cmake version {expected}' if name=='cmake' else expected):
        raise SystemExit('Host fixture tool version mismatch')
for path, pin in [('qbittorrent',lock['qbittorrent_commit']),('libtorrent-host',lock['libtorrent']['commit']),('libtorrent-host/deps/try_signal',lock['libtorrent']['try_signal_commit'])]:
    source=r/'.deps'/path
    if subprocess.check_output(['git','-C',str(source),'rev-parse','HEAD'],text=True).strip()!=pin:
        raise SystemExit('Host fixture source pin mismatch')
    if subprocess.check_output(['git','-C',str(source),'status','--porcelain'],text=True).strip():
        raise SystemExit('Dirty fixture source; refusing to build')
archive=r/'build/host-fixtures/boost-1.85.0.tar.xz'
if hashlib.sha256(archive.read_bytes()).hexdigest()!=lock['boost']['sha256']:
    raise SystemExit('Boost archive checksum mismatch')
PY
# Source archives/copies stay ignored and retain original licenses.
if [ ! -f .deps/boost-host/boost/version.hpp ]; then
    mkdir -p .deps/boost-host
    tar -xf "$QBT_FIXTURE_OUT/boost-1.85.0.tar.xz" --strip-components 1 -C .deps/boost-host
fi
if [ ! -f "$QBT_FIXTURE_OUT/qbt-source/CMakeLists.txt" ]; then
    mkdir -p "$QBT_FIXTURE_OUT/qbt-source"
    git -C .deps/qbittorrent archive 9213075dd5f7b352208361c6a84c1c115efc898e | tar -x -C "$QBT_FIXTURE_OUT/qbt-source"
fi
"$QBT_FIXTURE_CMAKE" -S .deps/libtorrent-host -B "$QBT_FIXTURE_OUT/libtorrent-build" -G Ninja \
    -DCMAKE_MAKE_PROGRAM=/opt/homebrew/opt/ninja/bin/ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX="$QBT_FIXTURE_OUT/prefix" -DCMAKE_OSX_ARCHITECTURES=arm64 \
    -DCMAKE_POLICY_DEFAULT_CMP0167=OLD -DBoost_NO_BOOST_CMAKE=ON -DBoost_NO_SYSTEM_PATHS=ON \
    -DBOOST_ROOT="$QBT_FIXTURE_ROOT/.deps/boost-host" -DOPENSSL_ROOT_DIR=/opt/homebrew/opt/openssl@3 \
    -Dbuild_tests=OFF -Dbuild_examples=OFF -Dbuild_tools=OFF -Dpython-bindings=OFF \
    > "$QBT_FIXTURE_OUT/libtorrent-configure.log" 2>&1
"$QBT_FIXTURE_CMAKE" --build "$QBT_FIXTURE_OUT/libtorrent-build" --parallel 4 > "$QBT_FIXTURE_OUT/libtorrent-build.log" 2>&1
"$QBT_FIXTURE_CMAKE" --install "$QBT_FIXTURE_OUT/libtorrent-build" > "$QBT_FIXTURE_OUT/libtorrent-install.log" 2>&1
"$QBT_FIXTURE_CMAKE" -S "$QBT_FIXTURE_OUT/qbt-source" -B "$QBT_FIXTURE_OUT/qbt-build" -G Ninja \
    -DCMAKE_MAKE_PROGRAM=/opt/homebrew/opt/ninja/bin/ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_OSX_ARCHITECTURES=arm64 -DCMAKE_PREFIX_PATH="$QBT_FIXTURE_OUT/prefix;/opt/homebrew/opt/qtbase;/opt/homebrew/opt/qttools" \
    -DQt6LinguistTools_DIR=/opt/homebrew/opt/qttools/lib/cmake/Qt6LinguistTools \
    -DCMAKE_POLICY_DEFAULT_CMP0167=OLD -DBoost_NO_BOOST_CMAKE=ON -DBoost_NO_SYSTEM_PATHS=ON \
    -DBOOST_ROOT="$QBT_FIXTURE_ROOT/.deps/boost-host" -DOPENSSL_ROOT_DIR=/opt/homebrew/opt/openssl@3 \
    -DGUI=OFF -DWEBUI=ON -DPLUGINS=ON -DSTACKTRACE=OFF > "$QBT_FIXTURE_OUT/qbt-configure.log" 2>&1
"$QBT_FIXTURE_CMAKE" --build "$QBT_FIXTURE_OUT/qbt-build" --parallel 4 > "$QBT_FIXTURE_OUT/qbt-build.log" 2>&1
"$QBT_FIXTURE_PYTHON" - <<'PY'
import hashlib,json,subprocess
from pathlib import Path
p=Path('build/host-fixtures');binary=p/'qbt-build/qbittorrent-nox.app/Contents/MacOS/qbittorrent-nox'
manifest={'qbittorrent_commit':'9213075dd5f7b352208361c6a84c1c115efc898e','binary_sha256':hashlib.sha256(binary.read_bytes()).hexdigest(),
          'qt_plugin_path':subprocess.check_output(['/opt/homebrew/opt/qtbase/bin/qmake','-query','QT_INSTALL_PLUGINS'],text=True).strip()}
(p/'build-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
print(json.dumps({'event':'host_fixture_build_passed',**manifest}))
PY
