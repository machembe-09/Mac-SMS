#!/bin/bash
P=tz.mac.sms; SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); adb root; sleep 5; adb wait-for-device
DB=/data/user/0/com.android.providers.telephony/databases/mmssms.db; adb shell "ls -la $DB /data/user_de/0/com.android.providers.telephony/databases/" | tail -1 | sed "s/^/@@ ls /"
t() { adb logcat -c; adb shell am instrument -w -e class "$P.FutaTest#$1" $P.test/androidx.test.runner.AndroidJUnitRunner | grep -E "Error|Exception|FAIL|OK \(" | head -4 | sed 's/^/@@ /'; adb logcat -d -s MTIHANI:I | grep -o "MTIHANI *: .*" | sed "s/MTIHANI *:/@@ [$SDK $V]/"; }
# sqlite3 haipo kwenye picha mpya za Android: hariri nje kisha rudisha
sq() { rm -f d.db*; adb pull $DB d.db >/dev/null 2>&1; adb pull $DB-wal d.db-wal >/dev/null 2>&1; python3 - "$1" "$2" <<'PY'
import sqlite3,sys
c=sqlite3.connect('d.db')
# vichochezi vya hifadhi ya simu hutumia vitendaji visivyopo hapa
t=c.execute("select name,sql from sqlite_master where type='trigger'").fetchall()
if sys.argv[1]!='soma':
    for n,_ in t:c.execute(f'drop trigger "{n}"')
    for q in sys.argv[2].split(';'):
        if q.strip():c.execute(q)
    for _,q in t:c.execute(q)
    c.commit();c.execute('pragma wal_checkpoint(truncate)')
print('\n'.join('@@ db '+str(r) for r in c.execute('select address,sub_id,count(*),min(body) from sms group by 1,2')))
print('@@ threads',c.execute('select _id,message_count,snippet from threads').fetchall())
PY
  if [ "$1" != soma ]; then adb push d.db $DB.n >/dev/null 2>&1; adb shell "rm -f $DB-wal $DB-shm $DB-journal; cat $DB.n > $DB; rm $DB.n; chown radio:radio $DB; restorecon $DB; kill \$(pidof com.android.phone)"; sleep 15; fi; }
adb shell content insert --uri content://sms --bind address:s:0700 --bind body:s:x >/dev/null 2>&1; sleep 3; adb shell ls -la $DB | sed "s/^/@@ ls /"
for V in zamani mpya; do
  adb uninstall $P >/dev/null 2>&1; adb uninstall $P.test >/dev/null 2>&1; sq andika "delete from sms;delete from threads"
  adb install -r -g $V.apk; adb install -r $V-t.apk
  if [ "$SDK" -ge 29 ]; then adb shell cmd role add-role-holder android.app.role.SMS $P; else adb shell settings put secure sms_default_application $P; adb shell appops set $P WRITE_SMS allow; fi; sleep 4
  t a_weka
  # Ujumbe wa laini iliyoondolewa kwenye simu
  sq andika "update sms set sub_id=99 where address='0711000002'"
  t b_futa; t c_toa
  echo "@@ mwisho"; sq soma
  adb logcat -d -b crash | grep -A12 "$P" | sed 's/^/@@CRASH /' | head -20
done
exit 0
