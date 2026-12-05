# Castora

**A minimal Android video player and sender-only TV caster.**

Castora is designed around a local video library, a distraction-free full-screen player, and a compact device remote.

## Planned experience

- Request video access on first launch and list permitted local videos by folder.
- Open a selected video directly in a full-screen player with auto-hiding playback controls.
- Keep device selection in one bottom action.
- Separate **DLNA / UPnP** discovery from **Google Cast** discovery and show only real connection state.
- Provide a remote screen with playback, seek, volume, audio-track and subtitle controls when the selected receiver supports those operations.
- Keep the UI minimal and avoid adding unrelated features.

## Android project

- Application ID: `com.simbuild.castora`
- Kotlin + Jetpack Compose
- Media3 ExoPlayer for local playback
- Minimum Android version: Android 6.0 (API 23)

## Current implementation status

The initial Android project includes the first-launch video permission flow, folder-grouped MediaStore listing, full-screen local playback, SSDP discovery for DLNA / UPnP MediaRenderers, a Google Cast SDK device picker, LAN streaming for local media, and initial DLNA AVTransport / Cast playback commands. The remote screen UI includes playback, volume, audio-track and subtitle controls, but track metadata/sidecar subtitle loading and device-specific validation are still incomplete. Google Cast Default Media Receiver supports text tracks but not selectable audio tracks; audio-track switching requires a compatible custom receiver. DLNA volume, seek, audio and subtitle capabilities vary by TV. No fake devices are shown as connected. A TV that only supports DLNA will not appear as a Google Cast receiver.

The [Figma UI concept](https://www.figma.com/design/qs2GoJBcW7ZGxXloQsoYrw) contains editable layouts for the library, player, device picker, and remote-control screens.

## Build

Open the project in Android Studio and run the `app` configuration, or use:

```bash
gradle assembleDebug
```

A successful build has not yet been verified in this environment.
