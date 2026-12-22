#!/usr/bin/env bash
# Runs inside the emulator job of device-checks.yml.
set -euo pipefail
PKG=in.thecodingant.folio.debug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell am instrument -w ${ONLY:+-e only "'$ONLY'"} -e class "${TESTS:-io.github.nitesh000.folio.FeatureChecks}" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee instrument.log || true
mkdir -p device-checks
adb pull "/sdcard/Android/data/$PKG/files/checks" device-checks/ || true
cp instrument.log device-checks/
adb logcat -d -s AndroidRuntime:E System.err:W folio:* Codex:* WM-WorkerWrapper:* > device-checks/logcat.txt || true
cat device-checks/checks/report.txt || true
grep -q "OK (1 test)" instrument.log
