mkdir -p out
adb install app/build/outputs/apk/release/*universal*.apk
adb shell pm grant com.simbuild.castora android.permission.READ_MEDIA_VIDEO
adb logcat -c
start() { adb shell am start -n com.simbuild.castora/.MainActivity >/dev/null; sleep 6; }
shot() {
  adb exec-out screencap -p > out/$1.png
  echo "== $1" >> out/result.txt
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb exec-out cat /sdcard/u.xml | grep -o 'text="[^"]\+"' | head -30 | tr '\n' ' ' >> out/result.txt
  echo >> out/result.txt
}
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null
  xy=$(adb exec-out cat /sdcard/u.xml | python3 -c 'import sys,re
m=re.search(r"text=\""+re.escape(sys.argv[1])+r"\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",sys.stdin.read())
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None' "$1")
  [ -n "$xy" ] && adb shell input tap $xy || echo "NOTFOUND $1" >> out/result.txt
  sleep 5
}
start; shot 1-home
tap "New Tab · Web"; shot 2-web
tap "youtube.com"; sleep 10; shot 3-youtube
adb shell input keyevent KEYCODE_HOME; sleep 3; start; shot 4-reopen
tap "Dim screen"; shot 5-dim
tap "Brighten"
tap "Mirror screen"; shot 6-mirror
adb shell input keyevent KEYCODE_BACK; sleep 3; adb shell input keyevent KEYCODE_BACK; sleep 3; shot 7-after-back
start; shot 8-again
echo "== crashes" >> out/result.txt
adb logcat -d | grep -A25 'FATAL EXCEPTION' | head -60 >> out/result.txt
echo "pid: $(adb shell pidof com.simbuild.castora)" >> out/result.txt
