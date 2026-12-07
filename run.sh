#!/usr/bin/env bash
# Starts the jar built by build.sh (the version named in version.txt).
cd "$(dirname "$0")"

VERSION="$(tr -d '\r\n ' < version.txt)"
JAR="target/vrchat-monitor-$VERSION.jar"

if [ ! -f "$JAR" ]; then
    echo "$JAR not found. Run ./build.sh first." >&2
    exit 1
fi
exec java -jar "$JAR"
