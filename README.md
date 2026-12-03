# Wi-Fi Report by Atlas (formerly NetDoc)

Android app that tells you whether slow Wi-Fi is the signal, a mesh node, a crowded channel, your router link, DNS, or your internet provider. Free, no ads, no account. Published by Rest On Request LLC dba Atlas Operator AI. Site: https://atlasoperator.ai/wifi-report/

## Flavors
- `play`: the Google Play app, id `ai.atlasoperator.wifireport`. No self-updater, no install permission.
- `sideload`: test build, same name, icon, colors, About screen and location disclosure as Play, but id `com.netdoc.app` and the public sideload signing key, so it installs over Gary's existing NetDoc install. It can update itself from the GitHub `latest` release.

### How the already-installed updater finds a new build
Phones already running NetDoc v0.7 (or earlier sideload builds) call `https://api.github.com/repos/gblanchard77-beep/netdoc/releases/tags/latest`, read `versionCode=N` from the release notes, and download the **first** asset whose name ends in `.apk`. CI therefore always uploads `NetDoc.apk` first (the download URL stays `https://github.com/gblanchard77-beep/netdoc/releases/download/latest/NetDoc.apk`) and may also attach `Wi-Fi-Report-by-Atlas.apk` as a second, identical copy. The in-app version must be higher than 7 (CI uses `github.run_number`, floored at 8). The repo is not renamed: the updater has that URL baked in.

## Build
```
gradle testPlayDebugUnitTest testSideloadDebugUnitTest
gradle bundlePlayRelease      # app/build/outputs/bundle/playRelease/app-play-release.aab (unsigned)
```
The release bundle is intentionally unsigned. The Play upload key is not in this repo; sign the bundle locally before uploading to Play Console. `app/netdoc-sideload.jks` is a public test key for sideload debug builds only and must never be used for Play.
