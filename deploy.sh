#!/usr/bin/env bash
# Build on Linux/WSL. The SSH destination is the Termux shell, not Debian.
set -euo pipefail
cd "$(dirname "$0")"
host=${1:-phone-termux}
debian() { ssh -T "$host" "proot-distro login debian -- $1"; }
if [[ ${2:-} == --setup ]]; then
    tar -C server -cf - bridge.py setup.sh build.sh schema.json AndroidManifest.xml |
        ssh -T "$host" 'proot-distro login debian -- bash -c "mkdir -p /root/PocketStudio && tar xf - -C /root/PocketStudio && bash /root/PocketStudio/setup.sh"'
    ssh -T "$host" 'cat > ~/start-studio && chmod 700 ~/start-studio' < server/start-studio
fi
cert=src/main/res/raw/bridge.pem
mkdir -p "$(dirname "$cert")"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
debian 'cat /root/PocketStudio/cert.pem' > "$tmp"
openssl x509 -in "$tmp" -noout -checkip 127.0.0.1
cp "$tmp" "$cert"
./gradlew assembleDebug --max-workers 4
adb install -r build/outputs/apk/debug/PocketStudio-debug.apk
debian 'cat /root/PocketStudio/token' | adb shell -T run-as jp.local.pocketstudio sh -c "'mkdir -p files && cat > files/token'"
adb shell am start -W -n jp.local.pocketstudio/.MainActivity
