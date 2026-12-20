#!/bin/sh
# Builds Box Breathing+ for the desktop with nothing but a JDK (17 or later): compiles, runs the
# checks, and makes build/box-breathing-plus.jar. Run from this folder: ./build.sh
set -e
cd "$(dirname "$0")"
# Java's class path separator: ';' on Windows (Git Bash), ':' everywhere else.
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
rm -rf build && mkdir -p build/classes build/test build/jar
javac --release 17 -d build/classes $(find src -name '*.java')
javac --release 17 -d build/test -cp build/classes $(find test -name '*.java')
java -Djava.awt.headless=true -cp "build/classes${SEP}build/test" dev.cosmoslab.boxbreathing.desktop.Checks
cp -r build/classes/. build/jar/
cp -r src/icons build/jar/
jar --create --file build/box-breathing-plus.jar --main-class dev.cosmoslab.boxbreathing.desktop.Main -C build/jar .
echo "Built build/box-breathing-plus.jar"
