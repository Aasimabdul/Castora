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

The initial Android project, permission flow, folder-grouped MediaStore video listing, and full-screen local playback foundation are in place. Device discovery and real receiver playback/control integrations are not complete yet. The device picker intentionally does **not** show fake devices or claim a connection. Google Cast requires a compatible Cast receiver; DLNA / UPnP support depends on the TV exposing a compatible media-renderer service.

The [Figma UI concept](https://www.figma.com/design/qs2GoJBcW7ZGxXloQsoYrw) contains editable layouts for the library, player, device picker, and remote-control screens.

## Build

Open the project in Android Studio and run the `app` configuration, or use:

```bash
gradle assembleDebug
```

A successful build has not yet been verified in this environment.
