# APK Extractor

A small Android app that lists installed applications and exports their APK files through Android's Storage Access Framework.

## Features

- Search installed applications by label or package name.
- User apps are shown by default; system apps can be included with a toggle.
- Single-file apps are exported as a directly usable `.apk` file.
- Split-installed apps are exported into a folder containing `base.apk` and every split APK.
- The selected export folder is remembered using a persistable document-tree permission.
- No root access, network permission, account, tracking, or advertising.

## Downloads

- [APK Extractor 1.0.0](https://zqx.lat/apk/APK-Extractor-v1.0.0.apk)
- SHA-256: `80740373ee106c86c1c7efbbf15bd2db3b0499f3bec8f22ddb4cd39b8accae73`


## Build

The included `build.sh` uses only the Android SDK command-line tools. It requires Java 8+ and Android platform/build-tools 36.

```bash
ANDROID_SDK_ROOT=/path/to/android-sdk ./build.sh
```

The output is `build/APK-Extractor-v1.0.0.apk`.
