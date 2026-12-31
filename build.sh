#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build
rm -f build/*.class
javac -source 21 -target 21 -encoding UTF-8 -Xlint:all -d build src/*.java
jar --create --file wserver.jar --main-class Main -C build .
