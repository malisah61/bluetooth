#!/bin/bash
set -e
gradle :app:assembleDebug :app:assembleDebugAndroidTest :sahte:assembleDebug --no-daemon
P=com.sahin.baglancal
adb install -r sahte/build/outputs/apk/debug/sahte-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for i in BLUETOOTH_CONNECT ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION POST_NOTIFICATIONS; do
  adb shell pm grant $P android.permission.$i || true
done
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_listener $P/$P.OturumErisimi
adb shell settings put secure enabled_accessibility_services $P/$P.DugmeServisi
adb shell settings put secure accessibility_enabled 1
adb shell cmd location set-location-enabled true || true
adb shell settings put secure location_mode 3 || true
adb emu geo fix 28.90 41.05 || true
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee sonuc.txt
mkdir -p ekran
adb pull /sdcard/Android/data/$P/files/. ekran/ || true
adb logcat -d | grep -E 'BaglanCal|AndroidRuntime' | tail -60 || true
grep -q "OK (" sonuc.txt
