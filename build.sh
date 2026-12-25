#!/bin/bash
# Pralume Vault Browser — build manual Java + aapt2/d8 (toolchain terbukti di mesin ini).
# Keystore RSA 4096 dibuat sekali di build/ dan TIDAK boleh diupload ke repo publik.
set -e
# Toolchain: JDK 17 + Android SDK platform 34 + build-tools 34.0.0.
# Atur TC (folder berisi jdk/ dan sdk/) atau ANDROID_HOME/ANDROID_SDK_ROOT.
if [ -n "$TC" ]; then
  export JAVA_HOME="${JAVA_HOME:-$TC/jdk}"
  BT="$TC/sdk/build-tools/34.0.0"
  AJAR="$TC/sdk/platforms/android-34/android.jar"
elif [ -n "$ANDROID_HOME" ]; then
  BT="$ANDROID_HOME/build-tools/34.0.0"
  AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
elif [ -n "$ANDROID_SDK_ROOT" ]; then
  BT="$ANDROID_SDK_ROOT/build-tools/34.0.0"
  AJAR="$ANDROID_SDK_ROOT/platforms/android-34/android.jar"
else
  echo "Atur TC atau ANDROID_HOME ke lokasi JDK 17 + Android SDK 34." >&2
  exit 1
fi
if [ -n "$JAVA_HOME" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi
cd "$(dirname "$0")"
OUT_APK="MultiMuse-v2.8.4.apk"

# --- unit test NavigationPolicy (murni JVM) ---
mkdir -p build/test-classes
javac -encoding UTF-8 --release 11 -d build/test-classes \
  src/app/pralume/vault/web/NavigationPolicy.java \
  test/app/pralume/vault/web/NavigationPolicyTest.java
java -cp build/test-classes app.pralume.vault.web.NavigationPolicyTest

# --- gerbang brand/batas: tidak boleh ada penanda terlarang di source ---
if grep -RInE "addJavascriptInterface|FLAG_SECURE|setUserAgentString|FF7A[1]A|E066[0]F" src/ res/ ; then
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
