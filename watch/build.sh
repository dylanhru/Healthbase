#!/bin/bash
# Builds and signs build/Healthbase-watch.apk on this Mac, without the Android SDK. Needs a Java 17 or later. Argument: the version, as on the phone.
set -euo pipefail
cd "$(dirname "$0")"
. tools/fetch.sh
W="$T/wear" # Google's libraries for the tile and the watch face button
[ -f "$W/.done" ] || { python3 tools/resolve.py "$W" androidx.wear.tiles:tiles:1.6.2 androidx.wear.watchface:watchface-complications-data-source:1.3.0 && touch "$W/.done"; }
VERSION=${1:?the version, for example 1.75}
CODE=$(echo "$VERSION" | awk -F. '{print $1*1000 + $2}')
B="$PWD/build/work"; rm -rf "$B"; mkdir -p "$B/gen" "$B/classes" "$B/sign"
KEY="$HOME/Library/Application Support/Healthbase Signing"
"$T/aapt2" compile --dir res -o "$B/res.zip"
"$T/aapt2" link -I "$T/android-all.jar" --manifest AndroidManifest.xml --java "$B/gen" --min-sdk-version 30 --target-sdk-version 34 --version-code "$CODE" --version-name "$VERSION" -o "$B/res.apk" "$B/res.zip"
if "$T/aapt2" dump permissions "$B/res.apk" | grep -q 'INTERNET\|NETWORK'; then echo "The app must not ask for internet access" >&2; exit 1; fi
P=../app/src/main/java/app/openring/core
javac -nowarn -Xlint:-options --release 17 -encoding UTF-8 -cp "$T/android-all.jar:$W/*" -d "$B/classes" $(find src "$B/gen" -name '*.java') $P/WatchSettings.java $P/WatchLedger.java $P/WatchUpdate.java
jar cf "$B/classes.jar" -C "$B/classes" .
java -cp "$T/r8-9.6.3.jar" com.android.tools.r8.R8 --release --min-api 30 --pg-conf tools/keep.pro --lib "$(java -XshowSettings:properties -version 2>&1 | awk '/java.home/{print $3}')" --lib "$T/android-all.jar" --output "$B" "$B/classes.jar" "$W"/*.jar 2>&1 | grep -v "^Warning\|^Info\|^Missing" || true
[ -f "$B/classes.dex" ] && [ ! -f "$B/classes2.dex" ]
python3 tools/pack.py "$B/res.apk" "$B/classes.dex" "$B/unsigned.apk"
# Android only installs an update that is signed with the same key, so this key must not be lost. It is never committed.
mkdir -p "$KEY"; chmod 700 "$KEY"
if [ ! -f "$KEY/watch.p12" ]; then
  (umask 077; openssl rand -hex 24 > "$KEY/watch-password")
  keytool -genkeypair -keystore "$KEY/watch.p12" -storetype PKCS12 -storepass:file "$KEY/watch-password" -alias watch -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=Healthbase" 2>/dev/null
  chmod 600 "$KEY/watch.p12"
fi
javac -d "$B/sign" -cp "$T/apksig-9.5.3.jar" tools/Sign.java
java -cp "$B/sign:$T/apksig-9.5.3.jar" Sign "$KEY/watch.p12" "$KEY/watch-password" "$B/unsigned.apk" build/Healthbase-watch.apk
echo "watch/build/Healthbase-watch.apk, version $VERSION ($CODE), $(du -h build/Healthbase-watch.apk | cut -f1 | tr -d ' ')"
