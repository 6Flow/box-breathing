#!/bin/sh
# jpackage writes the .deb's Depends from the build machine's package names (on Ubuntu 24.04, for
# example, libasound2t64), which Debian 12 based systems such as AV Linux do not have. This rewrites
# it to the few libraries the bundled Java actually needs, by names both Debian and Ubuntu know.
# Usage: fix-deb-depends.sh path/to/package.deb
set -e
deb="$1"
work=$(mktemp -d)
dpkg-deb -R "$deb" "$work"
sed -i 's/^Depends:.*/Depends: libasound2 | libasound2t64, libc6, libfreetype6, libx11-6, libxext6, libxi6, libxrender1, libxtst6, xdg-utils/' "$work/DEBIAN/control"
grep '^Depends:' "$work/DEBIAN/control"
fakeroot dpkg-deb -b "$work" "$deb" >/dev/null
rm -rf "$work"
