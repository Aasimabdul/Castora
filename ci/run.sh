ffmpeg -loglevel error -f lavfi -i testsrc=size=640x360:rate=25 -t 30 -c:v libx264 -pix_fmt yuv420p clip.mp4
echo '<video src="clip.mp4" controls autoplay muted></video>' > page.html
python3 -m http.server 9000 >http.log 2>&1 &
adb install -g app/build/outputs/apk/release/app-x86_64-release.apk && python3 ci/smoke.py
