#!/usr/bin/env bash
# Builds target/vrchat-monitor-<version>.jar (a single runnable jar).
#
#   ./build.sh          bump x.y.Z (patch), then build
#   ./build.sh minor    bump x.Y.0, then build
#   ./build.sh major    bump X.0.0, then build
#   ./build.sh none     build the current version without bumping
#
# version.txt is only updated after the build succeeds.
#
# Needs a JDK (javac and jar on PATH) and curl or wget. Libraries listed in
# deps.txt are downloaded into lib/ the first time and reused afterwards.
set -euo pipefail
cd "$(dirname "$0")"

die() { echo "ERROR: $*" >&2; exit 1; }

echo "========================================"
echo " VRChat Monitor - build"
echo "========================================"

# ---- version ----------------------------------------------------------------
[ -f version.txt ] || echo "1.0.0" > version.txt
VERSION="$(tr -d '\r\n ' < version.txt)"
IFS=. read -r MAJOR MINOR PATCH <<< "$VERSION"

BUMPED=0
case "${1:-patch}" in
    none)      ;;
    patch)     PATCH=$((PATCH + 1)); BUMPED=1 ;;
    minor)     MINOR=$((MINOR + 1)); PATCH=0; BUMPED=1 ;;
    major|-mv) MAJOR=$((MAJOR + 1)); MINOR=0; PATCH=0; BUMPED=1 ;;
    *)         die "unknown option '$1' (use: patch, minor, major or none)" ;;
esac
VERSION="$MAJOR.$MINOR.$PATCH"
echo "Building version: $VERSION"

# ---- tools ------------------------------------------------------------------
command -v javac >/dev/null || die "javac not found. Install a JDK (e.g. sudo apt install default-jdk)."
command -v jar   >/dev/null || die "jar not found. Install a JDK (e.g. sudo apt install default-jdk)."

download() { # download <url> <file>
    if   command -v curl >/dev/null; then curl -fsSL "$1" -o "$2"
    elif command -v wget >/dev/null; then wget -q "$1" -O "$2"
    else die "curl or wget is required to download libraries"
    fi
}

# ---- libraries --------------------------------------------------------------
echo "Checking libraries..."
mkdir -p lib
while read -r name url _; do
    case "$name" in ""|\#*) continue ;; esac
    if [ ! -f "lib/$name" ]; then
        echo "  downloading $name"
        download "$url" "lib/$name" || { rm -f "lib/$name"; die "failed to download $name"; }
    fi
done < <(tr -d '\r' < deps.txt)

# ---- compile ----------------------------------------------------------------
echo "Compiling..."
rm -rf build
mkdir -p build/classes
javac -encoding UTF-8 -cp "lib/*" -d build/classes src/vrcmonitor/*.java

# ---- package: classes + all libraries in one jar -----------------------------
echo "Packaging..."
(
    cd build/classes
    for lib in ../../lib/*.jar; do jar xf "$lib"; done
    rm -f META-INF/*.SF META-INF/*.DSA META-INF/*.RSA META-INF/MANIFEST.MF module-info.class
)

printf 'Main-Class: vrcmonitor.VRChatMonitor\nImplementation-Version: %s\n' "$VERSION" > build/manifest.txt

mkdir -p target
jar --create --file "target/vrchat-monitor-$VERSION.jar" --manifest build/manifest.txt -C build/classes .

if [ "$BUMPED" = 1 ]; then
    echo "$VERSION" > version.txt
    echo "version.txt updated to $VERSION"
fi

rm -rf build
echo
echo "========================================"
echo " Build successful: v$VERSION"
echo "========================================"
echo " target/vrchat-monitor-$VERSION.jar"
echo " Run it with ./run.sh"
