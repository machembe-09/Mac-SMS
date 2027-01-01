#!/bin/bash
P=tz.mac.sms; SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); adb root; sleep 5; adb wait-for-device
DB=/data/user_de/0/com.android.providers.telephony/databases/mmssms.db
t() { adb logcat -c; adb shell am instrument -w -e class "$P.FutaTest#$1" $P.test/androidx.test.runner.AndroidJUnitRunner | grep -E "Error|Exception|FAIL|OK \(" | head -4 | sed 's/^/@@ /'; adb logcat -d -s MTIHANI:I | grep -o "MTIHANI *: .*" | sed "s/MTIHANI *:/@@ [$SDK $V]/"; }
for V in zamani mpya; do
  adb uninstall $P >/dev/null 2>&1; adb uninstall $P.test >/dev/null 2>&1; adb shell "sqlite3 $DB 'delete from sms; delete from threads;'"
  adb install -r -g $V.apk; adb install -r $V-t.apk
  if [ "$SDK" -ge 29 ]; then adb shell cmd role add-role-holder android.app.role.SMS $P; else adb shell settings put secure sms_default_application $P; adb shell appops set $P WRITE_SMS allow; fi; sleep 4
  t a_weka
  # Ujumbe wa laini iliyoondolewa kwenye simu
  adb shell "sqlite3 $DB \"update sms set sub_id=99 where address='0711000002'; select address,sub_id,count(*) from sms group by 1,2\"" | sed 's/^/@@ db /'
  t b_futa; t c_toa
  adb shell "sqlite3 $DB \"select address,sub_id,body from sms\"" | sed 's/^/@@ mwisho /'
  adb logcat -d -b crash | grep -A12 "$P" | sed 's/^/@@CRASH /' | head -20
done
exit 0
