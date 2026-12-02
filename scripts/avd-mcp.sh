#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Launch the project-AVD screen-control MCP server (or its CLI: avd-mcp.sh call <tool> '<json>').
set -euo pipefail
QBT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source "$QBT_ROOT/scripts/env.sh"
exec "${QBT_HOST_PYTHON:-/opt/homebrew/bin/python3}" "$QBT_ROOT/scripts/avd_mcp.py" "$@"
