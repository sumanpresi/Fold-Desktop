#!/usr/bin/env bash
# Verifies a release APK exactly the same way for public releases and signed QA builds:
# signed, not with the public shared debug key, not debuggable, right launcher activity, no blocked permissions.
# Usage: verify-release-apk.sh <apk>. Outputs: cert=<signing certificate SHA-256>, sha256=<APK SHA-256>.
set -euo pipefail
APK="$1"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$BT/apksigner" verify --verbose --print-certs "$APK" > signing.txt
cat signing.txt
CERT=$(grep -m1 'certificate SHA-256 digest' signing.txt | awk '{print $NF}' | tr -d ':' | tr 'A-F' 'a-f')
# Certificate SHA-256 of the old public shared debug key (app/folddesk-shared-debug.jks, removed in v1.21.1).
SHARED=6caf0cfe5febe74dfd9a8b6db7b02a71b06225af270c293a8208862c36aae822
echo "Signing certificate SHA-256: $CERT"
if [ -z "$CERT" ]; then echo "APK is not signed"; exit 1; fi
if [ "$CERT" = "$SHARED" ]; then echo "APK is signed with the public shared key; refusing"; exit 1; fi
"$BT/aapt2" dump badging "$APK" > badging.txt
head -1 badging.txt
if grep -q "application-debuggable" badging.txt; then echo "APK is debuggable"; exit 1; fi
grep -q "launchable-activity: name='com.folddesk.os.MainActivity'" badging.txt
# Play Protect blocks sideloaded installs (India and other regions) of apps declaring some of these; never ship them.
MANIFEST=$("$BT/aapt2" dump xmltree "$APK" --file AndroidManifest.xml)
for p in BIND_NOTIFICATION_LISTENER_SERVICE BIND_ACCESSIBILITY_SERVICE RECEIVE_SMS READ_SMS QUERY_ALL_PACKAGES MANAGE_EXTERNAL_STORAGE; do
  if echo "$MANIFEST" | grep -q "$p"; then echo "APK declares $p, which FoldDesk must not ship"; exit 1; fi
done
echo "cert=$CERT" >> "$GITHUB_OUTPUT"
echo "sha256=$(sha256sum "$APK" | awk '{print $1}')" >> "$GITHUB_OUTPUT"
