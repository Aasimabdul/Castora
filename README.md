# Castora

**A lightweight, sender-only video caster for Android.** Browse local videos, choose a receiver, and control playback from one compact remote screen.

> Status: active development. CI builds are automated; real-device validation is still needed across TV brands and Chromecast receiver types. Do not treat every receiver feature as universally supported.

## What works in the current Android build

- MediaStore video library grouped by folder, with optional folder filtering from Settings.
- First-launch media permission request and a persistent folder picker.
- Dark and light appearance options.
- DLNA / UPnP MediaRenderer discovery over the local network.
- Google Cast device picker through the official Cast SDK.
- Initial media handoff and playback controls for supported receivers.
- Cast volume control and audio/text-track selection when the receiver exposes those tracks.
- Web video casting: browse to a page and cast compatible direct video URLs detected from page resources or HTML video elements. Direct MP4/WebM and HLS (`.m3u` / `.m3u8`), DASH (`.mpd`), and Smooth Streaming (`.ism/manifest`) manifests are recognized even when query strings or URL fragments are present. DRM sites such as YouTube and Netflix are not supported as generic web streams.
- Casting keeps running with the screen off.
- A remote-first flow: selecting a video opens the remote screen; there is no separate local playback screen.
- A **New Tab · Web** screen with an address/search bar, direct video-link navigation, and quick shortcuts for Google, YouTube, Wikipedia, Reddit, Instagram, and Facebook. Web playback depends on the website's Android WebView support; sites that block embedded playback may still require opening their own supported player.

## Web playback compatibility\n\nThe New Tab screen uses Android WebView with JavaScript, DOM storage, and media playback enabled. Paste a full `https://` video URL or enter a website/search term. Some streaming sites restrict playback inside embedded browsers, require sign-in, or use DRM that WebView cannot play; those restrictions are site-controlled.\n\n## Receiver compatibility matters

Google Cast and DLNA / UPnP are separate protocols. A DLNA-only TV will not appear in the Google Cast picker, and a Cast-only receiver may not appear in DLNA discovery. Audio track selection, subtitles, seeking, volume, and picture/aspect-ratio controls depend on the receiver and media format. The default Google Cast receiver does not provide every advanced audio-track capability. The app must not claim a device is connected merely because it was discovered.

## Install / build

- Open the repository in Android Studio and build the app module.
- GitHub Actions builds debug and optimized release APKs on pushes and pull requests.
- Download the latest successful run's **Artifacts** from [GitHub Actions](https://github.com/Aasimabdul/Castora/actions).
- Release APKs are R8/resource-shrunk and split by ABI, plus a universal APK. Actual APK size is reported by the build artifact; the 10 MB goal is not guaranteed until measured on a signed release build.

## Test and report bugs

Please include:
1. Phone model and Android version.
2. TV / receiver brand and model.
3. Protocol used: Google Cast or DLNA / UPnP.
4. Exact steps, expected result, actual result.
5. Whether the problem happens every time; attach a screenshot or logcat excerpt if possible.

Use [Bug report](https://github.com/Aasimabdul/Castora/issues/new?template=bug_report.yml) for reproducible issues, and [Feature request](https://github.com/Aasimabdul/Castora/issues/new?template=feature_request.yml) for suggestions. Please do not post private network details, passwords, or personal media.

## Roadmap

- Broader TV / Chromecast hardware testing and connection recovery.
- DLNA RenderingControl support for compatible volume controls.
- Reliable sidecar subtitle discovery and per-receiver track validation.
- Receiver-aware aspect-ratio / display-mode controls where supported.
- Windows / Linux integration with the separate Beam receiver/remote workflow.

## License

MIT. See [LICENSE](LICENSE).
