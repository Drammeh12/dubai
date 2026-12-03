#!/bin/bash
# Runs the Mira test build on an emulator: sets up an owner, types commands, and takes screenshots.
set -x
APK=$(ls apk/*.apk | head -1)
PKG=com.bashlucent.mira.test
MAIN=$PKG/com.bashlucent.mira.MainActivity
mkdir -p shots

shot() { sleep "${2:-4}"; adb exec-out screencap -p > "shots/$1.png"; }
say() { adb shell "am start -n $MAIN --es demo_say '$1'" >/dev/null; sleep "${2:-3}"; }

adb install -r -g "$APK"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow

# A contact to talk about
adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:"
RID=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | tail -1 | sed 's/.*_id=\([0-9]*\).*/\1/')
adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'John Ade'"
adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$RID --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:08031234567 --bind data2:i:2"

adb shell am start -n $MAIN
shot 01-first-open 6

adb shell "am start -n $MAIN --es demo_name Saleem"
shot 02-home 4

say "what can you do"
shot 03-what-can-you-do

say "my brother is John"
say "tell my brother I am on my way"
shot 04-message-to-my-brother
say "no"

say "remember my car is parked at level 2"
say "where is my car"
shot 05-memory

say "how much battery do I have"
say "remind me to call Mum at 5 pm"
say "what are my reminders"
shot 06-battery-and-reminders

say "who won the world cup in 2022"
shot 07-smart-answers-off

say "turn on the torch"
say "wake me up at 6 30 am"
say "set a timer for 10 minutes" 4
adb shell "am start -n $MAIN"
say "play Burna Boy"
adb shell "am start -n $MAIN"
say "read my messages"
say "who called me"
say "go back"
say "abeg tell am say I dey come"
say "yes"
say "what do you remember"
shot 08-more-commands

adb shell "am start -n $MAIN --es demo_open settings"
shot 09-settings
adb shell input keyevent 4

adb shell "am start -n $MAIN --es demo_open access"
shot 10-app-access
adb shell input keyevent 4

adb shell "am start -n $MAIN --es demo_open orb"
sleep 1
adb shell input keyevent 3
shot 11-orb-over-home-screen 3

adb shell "am start -n $MAIN --es demo_open log"
shot 12-activity-log

# Hey Mira: turn it on and check the waiting notification
adb shell "am start -n $MAIN --ez demo_wake true"
sleep 15
adb shell cmd statusbar expand-notifications
shot 13-hey-mira-waiting 3
adb shell cmd statusbar collapse
adb shell dumpsys notification --noredact | grep -i "android.title=" | grep -i mira > shots/notifications.txt || true

adb logcat -d -s MiraChat:I > shots/transcript.txt || true
adb logcat -d -b crash > shots/crash-log.txt || true
adb logcat -d -s AndroidRuntime:E > shots/errors.txt || true
exit 0
