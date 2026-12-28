#!/bin/bash
# Tests the watch app in an Android simulation (Robolectric) and saves round pictures in the folder given. Run build.sh first.
set -euo pipefail
cd "$(dirname "$0")/.."
. tools/fetch.sh
P=${1:-build/screens}; mkdir -p "$P"; P=$(cd "$P" && pwd)
B="$PWD/build/work"; L="$T/robolectric"
[ -f "$L/.done" ] || { python3 tools/resolve.py "$L" org.robolectric:robolectric:4.18.1 junit:junit:4.13.2 && touch "$L/.done"; }
O="$B/screens"; rm -rf "$O"; mkdir -p "$O/com/android/tools"
printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=app.openring.watch\n' "$PWD/AndroidManifest.xml" "$B/res.apk" > "$O/com/android/tools/test_config.properties"
javac -nowarn -d "$O" -cp "$B/classes:$T/wear/*:$T/android-all.jar:$L/*" tests/WatchTest.java
java -Duser.home="$T/home" -Dpictures="$P" -XX:TieredStopAtLevel=1 --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED --add-opens=java.base/java.io=ALL-UNNAMED --add-opens=java.base/java.net=ALL-UNNAMED --add-opens=java.base/jdk.internal.access=ALL-UNNAMED --enable-native-access=ALL-UNNAMED \
  -cp "$O:$B/classes:$T/wear/*:$L/*:$T/android-all.jar" org.junit.runner.JUnitCore app.openring.watch.WatchTest
