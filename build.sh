#!/bin/bash
# Privat Muse — build manual Java + aapt2/d8.
# Butuh JDK 17+ di PATH dan Android SDK (ANDROID_HOME) dengan
# build-tools 34.0.0 + platform android-34.
# Keystore RSA 4096 dibuat sekali di build/ dan tidak ikut repo.
set -e
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_ROOT" ]; then
  echo "ANDROID_HOME belum diatur" >&2; exit 1
fi
BT="$SDK_ROOT/build-tools/34.0.0"
AJAR="$SDK_ROOT/platforms/android-34/android.jar"
cd "$(dirname "$0")"
OUT_APK="PrivatMuse-v3.2.0.apk"

# --- unit test NavigationPolicy (murni JVM) ---
mkdir -p build/test-classes
javac -encoding UTF-8 --release 11 -d build/test-classes \
  src/app/pralume/vault/web/NavigationPolicy.java \
  test/app/pralume/vault/web/NavigationPolicyTest.java
java -cp build/test-classes app.pralume.vault.web.NavigationPolicyTest

# --- gerbang brand/batas: tidak boleh ada penanda terlarang di source ---
if grep -RInE "addJavascriptInterface|FLAG_SECURE|setUserAgentString|FF7A1A|E0660F" src/ res/ ; then
  echo "GERBANG GAGAL: penanda terlarang ditemukan di src/" >&2; exit 1
fi
echo "gerbang batas: bersih"

rm -rf build/out && mkdir -p build/out/classes build/out/dex build/out/gen
$BT/aapt2 compile --dir res -o build/out/res.zip
$BT/aapt2 link -I $AJAR --manifest AndroidManifest.xml --java build/out/gen \
  -o build/out/unsigned.apk build/out/res.zip
find src build/out/gen -name "*.java" > build/out/sources.txt
javac -encoding UTF-8 --release 11 -classpath "$AJAR:libs/webkit-1.12.1-classes.jar" \
  -d build/out/classes @build/out/sources.txt
$BT/d8 --min-api 24 --lib $AJAR --output build/out/dex \
  $(find build/out/classes -name "*.class") libs/webkit-1.12.1-classes.jar
cp build/out/dex/classes.dex build/out/classes.dex
cd build/out && zip -q unsigned.apk classes.dex && rm classes.dex && cd ../..
$BT/zipalign -p -f 4 build/out/unsigned.apk build/out/aligned.apk

if [ ! -f build/pralume.keystore ]; then
  if [ ! -f build/ks_pass.txt ]; then
    python3 -c "import secrets,string; print(''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range(32)))" > build/ks_pass.txt
    chmod 600 build/ks_pass.txt
  fi
  KS_PASS=$(cat build/ks_pass.txt)
  keytool -genkeypair -keystore build/pralume.keystore -alias pralume \
    -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 10950 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Pralume Vault,O=Jawaadalah,C=ID" >/dev/null 2>&1
  echo "keystore RSA 4096 baru dibuat di build/pralume.keystore"
fi
KS_PASS=$(cat build/ks_pass.txt)
$BT/apksigner sign --v2-signing-enabled true --v3-signing-enabled true \
  --ks build/pralume.keystore --ks-pass pass:"$KS_PASS" --key-pass pass:"$KS_PASS" \
  --out "$OUT_APK" build/out/aligned.apk
$BT/apksigner verify --verbose --print-certs "$OUT_APK" | head -12
$BT/aapt2 dump badging "$OUT_APK" | head -6
$BT/aapt2 dump permissions "$OUT_APK"
ls -la "$OUT_APK"
sha256sum "$OUT_APK"
