import subprocess, time, re
def adb(*a): return subprocess.run(["adb",*a],capture_output=True,text=True,errors="replace").stdout
def ui():
    adb("shell","uiautomator","dump","/sdcard/u.xml"); return adb("shell","cat","/sdcard/u.xml")
def texts(): return " | ".join(x for x in re.findall(r'(?:text|content-desc)="([^"]+)"', ui()))
def tap(label, cls=None):
    for n in re.findall(r"<node [^>]*>", ui()):
        if (f'text="{label}"' in n or f'content-desc="{label}"' in n or (cls and cls in n)):
            x1,y1,x2,y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
            adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2)); time.sleep(6); return True
    return False
def report(step, ok=True):
    crash = [l for l in adb("logcat","-d").splitlines() if "FATAL EXCEPTION" in l or (" E " in l and "AndroidRuntime" in l)][:20]
    print(f"::notice title={step}::tapped={ok} crash={bool(crash)} screen={texts()[:600]}")
    if crash: print(f"::warning title={step} crash::" + "%0A".join(l[31:200] for l in crash))
    open(f"{step}.png","wb").write(subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
def shot(n): open(n+".png","wb").write(subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
adb("shell","am","start","-n","com.simbuild.castora/.MainActivity"); time.sleep(8); shot("a-home")
tap("Deny"); tap("New Tab · Web"); tap("__none__","android.widget.EditText"); adb("shell","input","text","x")
adb("shell","input","keyevent","KEYCODE_MOVE_END"); [adb("shell","input","keyevent",*["67"]*40)]; adb("shell","input","text","http://10.0.2.2:9000/page.html"); tap("Go"); time.sleep(12); shot("b-web")
tap("Cast video (1 found)"); time.sleep(5); shot("c-after")
adb("shell","am","force-stop","com.simbuild.castora"); adb("shell","am","start","-n","com.simbuild.castora/.MainActivity"); time.sleep(8)
tap("Movies"); tap("clip.mp4"); shot("d-remote")
