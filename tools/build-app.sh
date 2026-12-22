#!/bin/bash
# Runs in the tool image, from build.sh.
set -euo pipefail
cd /w; O=$(mktemp -d); mkdir -p $O/{gen,c,s,t,d}
K=keys/release.keystore
[ -f $K ] || { (umask 077; head -c 24 /dev/urandom | base64 > keys/password)
  keytool -genkeypair -keystore $K -storepass:file keys/password -keypass:file keys/password -alias qol -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=CarPlay Quality of Life" 2>/dev/null; }
aapt package -f -M app/AndroidManifest.xml -S app/res -I "$FRAMEWORK_RES" --min-sdk-version 19 --target-sdk-version 19 -F $O/u.apk -J $O/gen
J="javac -nowarn -Xlint:-options -encoding UTF-8 --release 8"
$J -cp "$ANDROID_JAR" -d $O/s $(find app/stubs -name '*.java')
$J -cp "$ANDROID_JAR:$O/s" -d $O/c $(find app/src $O/gen -name '*.java')
$J -cp "$O/c" -d $O/t $(find app/test -name '*.java')
java -cp "$O/c:$O/t" com.carplayqol.SwitcherTest
mksh tools/shtest.sh
H=$(dirname $(dirname $(readlink -f $(command -v javac))))
java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 19 --release --lib "$ANDROID_JAR" --lib $H --classpath $O/s --output $O/d $(find $O/c -name '*.class')
python3 tools/apicheck.py $O/d/classes.dex "$ANDROID_JAR"
(cd $O/d && zip -q $O/u.apk classes.dex)
zipalign -f 4 $O/u.apk $O/a.apk
apksigner sign --ks $K --ks-pass file:keys/password --ks-key-alias qol --v1-signing-enabled true --v2-signing-enabled false --v4-signing-enabled false --min-sdk-version 9 --out package/app/carplay-qol.apk $O/a.apk
apksigner verify --min-sdk-version 19 package/app/carplay-qol.apk && echo signed
