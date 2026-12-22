#!/usr/bin/env bash
# Run in the Debian installation, alongside bridge.py.
set -euo pipefail
cd "$(dirname "$0")"
umask 077
mkdir -p lib
fetch() {
    local url=$1 path=$2 hash=$3
    if [[ ! -f $path ]]; then
        curl -fLsS "$url" -o "$path.part"
        echo "$hash  $path.part" | sha256sum -c -
        mv "$path.part" "$path"
    fi
    echo "$hash  $path" | sha256sum -c -
}
fetch https://repo.maven.apache.org/maven2/com/google/android/android/4.1.1.4/android-4.1.1.4.jar lib/android.jar 84072541cbb711eff89f7277100ff854929a446dba7ceb1b195c340e0b4fd3cb
fetch https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.5.35/r8-8.5.35.jar lib/r8.jar 4733945987ee0a840fafc34080b135259e01678412e07212b23f706334290294
if [[ ! -e token ]]; then openssl rand -hex 32 >token; fi
if [[ ! -e key.pem && ! -e cert.pem ]]; then
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes \
        -keyout key.pem -out cert.pem -days 3650 -subj /CN=localhost -addext subjectAltName=IP:127.0.0.1
fi
test -s token && test -s key.pem && test -s cert.pem || { echo "Incomplete credentials" >&2; exit 1; }
if [[ ! -e studio.jks && ! -e signpass ]]; then
    openssl rand -hex 32 >signpass
    keytool -genkeypair -keystore studio.jks -alias studio -keyalg RSA -validity 9000 \
        -dname CN=PocketStudio -storepass:file signpass -keypass:file signpass
fi
keytool -list -keystore studio.jks -storepass:file signpass >/dev/null
