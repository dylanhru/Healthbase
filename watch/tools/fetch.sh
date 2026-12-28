# The build tools, straight from Google and Maven Central. No Android SDK is installed. A file with another checksum is refused.
T="$HOME/Library/Caches/Timebase-android"; mkdir -p "$T"
get() { # name, checksum, address
  [ -f "$T/$1" ] || { curl -fL --progress-bar -o "$T/$1.part" "$3" && mv "$T/$1.part" "$T/$1"; }
  echo "$2  $T/$1" | shasum -a 256 -c - >/dev/null || { echo "$1 is not the expected file" >&2; exit 1; }
}
G=https://dl.google.com/dl/android/maven2/com/android/tools
get aapt2-9.5.3-16666295-osx.jar a43df4c45549e8a877a8d61b130ee255669eec8a36064f2fc8cd58206457f2a3 $G/build/aapt2/9.5.3-16666295/aapt2-9.5.3-16666295-osx.jar &
get apksig-9.5.3.jar 7ae2e5980c77d853e3513074ee7c822bbdcdcde1668889d17faa7fe8bc8aa821 $G/build/apksig/9.5.3/apksig-9.5.3.jar &
get r8-9.6.3.jar 1b6a1ae2e088c7821256c71e1e5df7b0d0b1e4ed397bede779bfe116754895ac $G/r8/9.6.3/r8-9.6.3.jar &
get android-all.jar 6be2218c6a53fe3c57bc22ebdc723edcb7270a8a6f187545708aa5c0ed813977 https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar &
for j in $(jobs -p); do wait $j; done
[ -x "$T/aapt2" ] || { unzip -qo "$T/aapt2-9.5.3-16666295-osx.jar" aapt2 -d "$T" && chmod +x "$T/aapt2"; }
