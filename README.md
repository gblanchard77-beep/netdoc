# Wi-Fi Report by Atlas (formerly NetDoc)

Android app that tells you whether slow Wi-Fi is the signal, a mesh node, a crowded channel, your router link, DNS, or your internet provider. Free, no ads, no account. Published by Rest On Request LLC dba Atlas Operator AI. Site: https://atlasoperator.ai/wifi-report/

## Flavors
- `play`: the Google Play app, id `ai.atlasoperator.wifireport`. No self-updater, no install permission.
- `sideload`: test build, id `com.netdoc.app`, can update itself from the GitHub `latest` release.

## Build
```
gradle testPlayDebugUnitTest testSideloadDebugUnitTest
gradle bundlePlayRelease      # app/build/outputs/bundle/playRelease/app-play-release.aab (unsigned)
```
The release bundle is intentionally unsigned. The Play upload key is not in this repo; sign the bundle locally before uploading to Play Console. `app/netdoc-sideload.jks` is a public test key for sideload debug builds only and must never be used for Play.
