#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
sh build.sh
javac -cp build -d build tests/Checks.java
python3 -u tests/check.py "$@"
