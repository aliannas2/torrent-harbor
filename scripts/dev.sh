#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail
QBT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source "$QBT_ROOT/scripts/env.sh"
exec "${QBT_HOST_PYTHON:-/opt/homebrew/bin/python3}" "$QBT_ROOT/scripts/dev.py" "$@"
