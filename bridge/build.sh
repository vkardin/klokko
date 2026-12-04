#!/usr/bin/env bash
# Builds a signed APK without Gradle: aapt2 -> javac -> d8 -> align -> apksigner.
set -euo pipefail
cd "$(dirname "$0")"
TOOLS=${TOOLS:-$HOME/android-tools}
SCRIPTS=${SCRIPTS:-$(pwd)/../tools-scripts}
VERSION=$(grep -o 'versionName="[^"]*"' src/main/AndroidManifest.xml | cut -d'"' -f2)
CODE=$(grep -o 'versionCode="[^"]*"' src/main/AndroidManifest.xml | cut -d'"' -f2)
KS=${KS:-$HOME/signing/nocta-release.jks}
KS_PASS=${KS_PASS:-$(cat "$HOME/signing/password.txt")}
OUT=build
rm -rf $OUT && mkdir -p $OUT/gen $OUT/classes $OUT/dex

"$TOOLS/aapt2" compile --dir src/main/res -o $OUT/res.zip
"$TOOLS/aapt2" link -I "$TOOLS/android.jar" --manifest src/main/AndroidManifest.xml \
  -A src/main/assets --java $OUT/gen --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$CODE" --version-name "$VERSION" -o $OUT/base.apk $OUT/res.zip

find src/main/java $OUT/gen -name '*.java' > $OUT/sources.txt
javac -nowarn -Xlint:none -encoding UTF-8 --release 8 -classpath "$TOOLS/android.jar" \
  -d $OUT/classes @$OUT/sources.txt > $OUT/javac.log 2>&1 || { grep -v -E "^warning: \[options\]|^Note:" $OUT/javac.log; exit 1; }
# this d8 build cannot read the unnamed MethodParameters entries newer javac emits; they carry no code
python3 "$SCRIPTS/strip_inner.py" $OUT/classes

java -cp "$TOOLS/d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$TOOLS/android.jar" \
  --output $OUT/dex $(find $OUT/classes -name '*.class')

cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q -X ../unsigned.apk classes.dex)
python3 "$SCRIPTS/zipalign.py" $OUT/unsigned.apk $OUT/aligned.apk
java -jar "$TOOLS/apksigner.jar" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --ks-key-alias nocta \
  --min-sdk-version 26 --out "$OUT/Klokko-bridge-$VERSION.apk" $OUT/aligned.apk
java -jar "$TOOLS/apksigner.jar" verify --min-sdk-version 26 "$OUT/Klokko-bridge-$VERSION.apk"
echo "built $OUT/Klokko-bridge-$VERSION.apk"
