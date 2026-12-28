#!/usr/bin/env bash
set -euo pipefail

: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to your Android SDK path}"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17 path}"

project_dir="$(cd "$(dirname "$0")" && pwd)"
build_tools="$ANDROID_SDK_ROOT/build-tools/35.0.0"
android_jar="$ANDROID_SDK_ROOT/platforms/android-35/android.jar"
mkdir -p "$project_dir/build"
run_dir="$(mktemp -d "$project_dir/build/run-XXXXXX")"
dist_dir="$project_dir/dist"
# التوقيع من keystore.properties (غير مرفوع على GitHub)
props="$project_dir/keystore.properties"
[[ -f "$props" ]] || { echo "keystore.properties غير موجود. انسخ keystore.properties.example واملأه." >&2; exit 1; }
prop() { sed -n "s/^$1=//p" "$props" | tr -d '\r'; }
keystore="$(prop storeFile)"; [[ "$keystore" = /* ]] || keystore="$project_dir/$keystore"
[[ -f "$keystore" ]] || { echo "ملف المفتاح غير موجود: $keystore" >&2; exit 1; }
export VX_STORE_PASS="$(prop storePassword)" VX_KEY_PASS="$(prop keyPassword)"
key_alias="$(prop keyAlias)"
version_code="$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' "$project_dir/app/build.gradle")"
version_name="$(sed -n "s/.*versionName '\(.*\)'.*/\1/p" "$project_dir/app/build.gradle")"
lame_aar="$project_dir/app/libs/TAndroidLame-1.1.aar"
lame_dir="$run_dir/lame"
ffmpeg_aar="$project_dir/app/libs/ffmpeg-kit-full-8.1.7.aar"
ffmpeg_dir="$run_dir/ffmpeg"
smart_common="$project_dir/app/libs/smart-exception-common-0.2.1.jar"
smart_java="$project_dir/app/libs/smart-exception-java-0.2.1.jar"

mkdir -p "$run_dir/gen" "$run_dir/classes" "$run_dir/dex" "$lame_dir" "$ffmpeg_dir" "$run_dir/native/lib" "$dist_dir"
unzip -q "$lame_aar" -d "$lame_dir"
unzip -q "$ffmpeg_aar" -d "$ffmpeg_dir"
"$build_tools/aapt2" compile --dir "$project_dir/app/src/main/res" -o "$run_dir/compiled.zip"
sed -e 's/${applicationId}/com.mohannadsatlink.videox/' -e 's/<manifest /<manifest package="com.mohannadsatlink.videox" /' "$project_dir/app/src/main/AndroidManifest.xml" > "$run_dir/AndroidManifest.xml"
"$build_tools/aapt2" link -I "$android_jar" --manifest "$run_dir/AndroidManifest.xml" \
  --java "$run_dir/gen" --min-sdk-version 26 --target-sdk-version 35 \
  --version-code "$version_code" --version-name "$version_name" -o "$run_dir/unsigned.apk" "$run_dir/compiled.zip"

"$JAVA_HOME/bin/java" -m jdk.compiler/com.sun.tools.javac.Main --release 8 -encoding UTF-8 -classpath "$android_jar:$lame_dir/classes.jar:$ffmpeg_dir/classes.jar:$smart_common:$smart_java" -d "$run_dir/classes" \
  $(find "$project_dir/app/src/main/java" "$run_dir/gen" -name '*.java')
"$build_tools/d8" --lib "$android_jar" --min-api 26 --release --output "$run_dir/dex" \
  $(find "$run_dir/classes" -name '*.class') "$lame_dir/classes.jar" "$ffmpeg_dir/classes.jar" "$smart_common" "$smart_java"
(cd "$run_dir/dex" && zip -q -j "$run_dir/unsigned.apk" classes.dex)
cp -R "$lame_dir/jni/." "$run_dir/native/lib/"
cp -R "$ffmpeg_dir/jni/." "$run_dir/native/lib/"
(cd "$run_dir/native" && zip -q -r "$run_dir/unsigned.apk" lib)

"$build_tools/zipalign" -f 4 "$run_dir/unsigned.apk" "$run_dir/aligned.apk"
"$build_tools/apksigner" sign --ks "$keystore" --ks-pass env:VX_STORE_PASS \
  --key-pass env:VX_KEY_PASS --ks-key-alias "$key_alias" \
  --out "$dist_dir/VideoX-Compressor-Pro-v$version_name.apk" "$run_dir/aligned.apk"
"$build_tools/apksigner" verify --verbose --print-certs "$dist_dir/VideoX-Compressor-Pro-v$version_name.apk"
echo "$dist_dir/VideoX-Compressor-Pro-v$version_name.apk"
