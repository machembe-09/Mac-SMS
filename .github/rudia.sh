#!/bin/bash
P=tz.mac.sms; F=0; n=0
ok() { if [[ "$2" =~ $3 ]]; then echo "@@OK $1: $2"; else echo "@@KOSA $1: [$2] badala ya [$3]"; F=1; fi; }
shot() { n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 300x -quality 55 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
sql() { adb shell "run-as $P cat databases/outbox.db" > o.db 2>/dev/null; adb shell "run-as $P cat databases/outbox.db-wal" > o.db-wal 2>/dev/null; adb shell "run-as $P cat databases/outbox.db-journal" > /dev/null 2>&1; python3 -c "
import sqlite3;print(';'.join('|'.join(map(str,r)) for r in sqlite3.connect('o.db').execute('select num,st,att,coalesce(rep,\"\"),coalesce(why,\"\") from o')))" 2>&1; }
typ() { adb shell content query --uri content://sms --projection type:body | tr -d '\r' | grep "$1" | grep -o 'type=[0-9]*' | sort | uniq -c | xargs; }
air() { if [ "$SDK" -ge 30 ]; then adb shell cmd connectivity airplane-mode $([ $1 = 1 ] && echo enable || echo disable); else adb shell settings put global airplane_mode_on $1; adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $([ $1 = 1 ] && echo true || echo false) >/dev/null; fi; sleep 12; }
hali() { curl -s localhost:8900/hali | python3 -c "import json,sys;r=json.load(sys.stdin).get('$1',{});print(r.get('status'),r.get('err'),len(r.get('hist',[])))"; }
python3 .github/seva.py & sleep 1
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); echo "SDK $SDK"; adb root; sleep 4; adb wait-for-device; adb logcat -c
adb install -r t.apk
for p in SEND_SMS READ_SMS RECEIVE_SMS READ_CONTACTS READ_PHONE_STATE READ_CALL_LOG POST_NOTIFICATIONS; do adb shell pm grant $P android.permission.$p 2>/dev/null; done
if [ "$SDK" -ge 29 ]; then adb shell cmd role add-role-holder android.app.role.SMS $P; else adb shell am start -a android.provider.Telephony.ACTION_CHANGE_DEFAULT -e package $P; sleep 4; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml; adb shell input tap $(python3 -c "import re;m=re.search(r'text=\"(?:YES|Yes|SET AS DEFAULT|Set as default)\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('u.xml').read());print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2)"); fi; sleep 3; adb shell settings get secure sms_default_application
adb shell am start -n $P/.MainActivity; sleep 6
tuma() { adb shell am start -a android.intent.action.SENDTO -d "sms:$1?body=$2" -n $P/.ConversationActivity; sleep 4; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml; b=$(python3 -c "
import re;s=open('u.xml').read();m=re.search(r'resource-id=\"tz.mac.sms:id/(?:send|btn_send|send_button|sendButton|btnSend)\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')"); [ -z "$b" ] && { echo "@@KOSA kitufe cha kutuma"; grep -o 'resource-id="[^"]*"' u.xml | sort -u | tr '\n' ' '; F=1; }; adb shell input tap $b; sleep 12; }
tuma 0712000001 Kawaida; ok "kawaida imekwenda" "$(typ Kawaida)" "^1 type=2$"; ok "haibaki kwenye foleni" "[$(sql)]" "^\[\]$"
air 1; tuma 0712000002 Imefeli; ok "imefeli" "$(typ Imefeli)" "^1 type=5$"; ok "inasubiri" "$(sql)" "0712000002\|wait\|1"; shot imefeli
air 0; sleep 20; echo "--- subiri jaribio lenyewe (dakika 2)"; for i in $(seq 1 30); do [ "$(typ Imefeli)" = "1 type=2" ] && break; sleep 8; done
ok "imekwenda yenyewe, moja tu" "$(typ Imefeli)" "^1 type=2$"; ok "foleni tupu" "[$(sql)]" "^\[\]$"; shot imekwenda
# --- SMS za kampuni
adb shell am force-stop $P; printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><boolean name="on" value="true" /><string name="user">boss</string><string name="pass">x</string></map>' > r.xml
adb push r.xml /data/local/tmp/r.xml >/dev/null; adb shell "chmod 644 /data/local/tmp/r.xml; run-as $P sh -c 'mkdir -p shared_prefs; cat /data/local/tmp/r.xml > shared_prefs/relay_prefs.xml'"
W() { curl -s -XPOST localhost:8900/weka -d "$1" >/dev/null; }
W '{"id":"q1","to":"+255712000011","b":"KampuniSawa"}'; adb shell am start -n $P/.RelayActivity 2>/dev/null; adb shell am start -n $P/.MainActivity; adb shell am broadcast -n $P/.RelayBootReceiver -a android.intent.action.BOOT_COMPLETED >/dev/null; sleep 40
ok "kampuni: imetumwa" "$(hali q1)" "^sent None"; ok "kampuni: kwenye simu" "$(typ KampuniSawa)" "^1 type=2$"
adb emu gsm voice unregistered; adb emu gsm data unregistered; sleep 10
LONG=$(python3 -c "print('KampuniNdefu '+'maneno mengi ya kujaza ujumbe '*7)")
W "{\"id\":\"q2\",\"to\":\"+255712000012\",\"b\":\"$LONG\"}"; W '{"id":"q3","to":"+255712000013","b":"KampuniTatu"}'; W '{"id":"q5","to":"+255712000015","b":"Zamani","exp":"2020-01-01T00:00:00+00:00"}'; sleep 45
echo "q2 $(hali q2) | q3 $(hali q3) | $(sql)"; ok "kampuni: inajaribiwa tena" "$(hali q3)" "^sending Inajaribiwa"; ok "iliyopita muda haitumwi" "$(hali q5) $(typ Zamani)" "^failed muda wake umepita"
W '{"id":"q4","to":"+255712000014","b":"KampuniNne"}'; sleep 40; echo "q4 $(hali q4)"; W '{"id":"q6","to":"+255712000016","b":"KampuniSita"}'; sleep 25; ok "laini mbovu: mpya hubaki kwenye seva" "$(hali q6)" "^pending"; shot kampuni
adb emu gsm voice home; adb emu gsm data home; echo "--- laini imerudi"; for i in $(seq 1 45); do a="$(hali q2)$(hali q3)$(hali q4)$(hali q6)"; [ "$(echo "$a" | grep -o sent | wc -l)" = 4 ] && break; sleep 20; done; echo "baada ya $((i*20))s"
for q in q2 q3 q4 q6; do ok "kampuni $q" "$(hali $q)" "^sent None"; done; ok "ndefu ni moja" "$(typ KampuniNdefu)" "^1 type=2$"; ok "tatu ni moja" "$(typ KampuniTatu)" "^1 type=2$"; ok "foleni tupu" "[$(sql)]" "^\[\]$"
adb logcat -d -b crash | grep -A25 "$P" | sed 's/^/@@CRASH /' | head -50; adb logcat -d -b crash | grep -q "$P" && F=1
kill %1; echo "@@MWISHO $F"; exit $F
