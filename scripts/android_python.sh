#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Build the pinned host and ARM64 Python using the existing Android library stage.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
source_tree=$root/.deps/python
out=$root/build/packaged-search/python
prefix=$root/build/m2-android/prefix/arm64-v8a
ndk=$root/build/m2-host/ndk/android-ndk-r27c/toolchains/llvm/prebuilt/darwin-x86_64/bin
python3 scripts/fetch_upstream.py python --verify-only
export PYTHONDONTWRITEBYTECODE=1
jobs=$(sysctl -n hw.ncpu)
mkdir -p "$out/host" "$out/target/Modules"
host_python=$out/host/python.exe
if [[ ! -x "$host_python" && ! -x "$out/host/python" ]]; then
    (cd "$out/host" && "$source_tree/configure" --without-ensurepip --disable-test-modules && make -j "$jobs")
fi
if [[ ! -x "$host_python" ]]; then host_python=$out/host/python; fi
cat > "$out/target/Modules/Setup.local" <<'MODULES'
*disabled*
_bz2 _lzma _ctypes _ctypes_test _sqlite3 readline _curses _curses_panel _tkinter _gdbm _dbm
MODULES
(
    cd "$out/target"
    export CC="$ndk/aarch64-linux-android30-clang" AR="$ndk/llvm-ar" RANLIB="$ndk/llvm-ranlib"
    export CFLAGS="-D__BIONIC_NO_PAGE_SIZE_MACRO" LDFLAGS="-Wl,-z,max-page-size=16384 -L$prefix/lib"
    export ZLIB_CFLAGS="-I$prefix/include" ZLIB_LIBS="-L$prefix/lib -lqbt_z"
    export ac_cv_file__dev_ptmx=yes ac_cv_file__dev_ptc=no MODULE_BUILDTYPE=static
    if [[ ! -f Makefile ]]; then
        "$source_tree/configure" --host=aarch64-linux-android --build="$("$source_tree/config.guess")" \
            --with-build-python="$host_python" --with-openssl="$prefix" --enable-shared --without-static-libpython \
            --without-ensurepip --disable-test-modules
    fi
    make -j "$jobs"
)

stage=$out/stage
jni=$stage/jniLibs/arm64-v8a
assets=$stage/assets/python
mkdir -p "$jni" "$assets"
cp "$out/target/libpython3.13.so" "$jni/"
"$ndk/aarch64-linux-android30-clang" -fPIE -pie -I"$out/target" -I"$source_tree/Include" \
    -Wl,-z,max-page-size=16384 -Wl,-rpath,'$ORIGIN' -L"$jni" -L"$prefix/lib" \
    "$root/native/android-python/launcher.c" -lpython3.13 -o "$jni/libqbtpython.so"
"$ndk/llvm-strip" --strip-unneeded "$jni/libqbtpython.so" "$jni/libpython3.13.so"
python3 - "$source_tree/Lib" "$assets/python313.zip" <<'PY'
from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZipFile

library, output = map(Path, sys.argv[1:])
with ZipFile(output, "w", ZIP_DEFLATED) as archive:
    for path in sorted(library.rglob("*.py")):
        relative = path.relative_to(library)
        if set(relative.parts).isdisjoint(("test", "tests", "ensurepip", "tkinter", "idlelib", "__pycache__")):
            archive.writestr(relative.as_posix(), path.read_bytes(), compress_type=ZIP_DEFLATED)
PY
cp "$source_tree/LICENSE" "$assets/CPython-LICENSE.txt"
