#!/usr/bin/env bash
# Runs inside the emulator job of engine.yml.
set -euo pipefail
PKG=io.github.nitesh000.folio.debug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb push model.gguf /data/local/tmp/model.gguf > /dev/null
adb shell am instrument -w -e model /data/local/tmp/model.gguf -e class io.github.nitesh000.folio.EngineLanes \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee engine.log
adb pull "/sdcard/Android/data/$PKG/files/engine.txt" engine.txt || true
cat engine.txt || true
grep -q "OK (1 test)" engine.log
