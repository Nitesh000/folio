#!/usr/bin/env bash
# Runs inside the emulator job of store-assets.yml.
set -euo pipefail
PKG=in.thecodingant.folio.debug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system screen_off_timeout 1800000
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon true
# Clean status bar: fixed time, full battery and signal, no notifications.
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0900
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e fully true
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false

adb shell screenrecord --bit-rate 8000000 --time-limit 180 /sdcard/folio.mp4 &
REC=$!
# Capped, so a stuck step still leaves the shots taken so far to pull below.
timeout 2400 adb shell am instrument -w -e class io.github.nitesh000.folio.StoreScreenshots "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee instrument.log || true
adb shell pkill -INT screenrecord || true
wait $REC || true
sleep 3

# Back gestures, recorded on their own so the frames can be checked for stalls.
adb shell screenrecord --bit-rate 8000000 --time-limit 60 /sdcard/back.mp4 &
REC=$!
sleep 1
timeout 300 adb shell am instrument -w -e class io.github.nitesh000.folio.BackGesture "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee back.log || true
adb shell pkill -INT screenrecord || true
wait $REC || true
sleep 3

mkdir -p store-assets
adb pull /sdcard/back.mp4 store-assets/back.mp4 || true
cp back.log store-assets/
adb pull "/sdcard/Android/data/$PKG/files/store" store-assets/ || true
adb pull /sdcard/folio.mp4 store-assets/folio.mp4 || true
cp instrument.log store-assets/
adb logcat -d -s AndroidRuntime:E System.err:W folio:* Codex:* > store-assets/logcat.txt || true
ls -la store-assets || true
# When each shot was taken, so a slow step shows up in the job log.
grep "store shot" store-assets/logcat.txt || true
grep -q "OK (1 test)" instrument.log
