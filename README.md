# APK Installer + Extractor

A small native Android utility for installing APK packages and backing up installed apps. It uses Android's platform package installer and Storage Access Framework, with no root, account, ads, tracking, or network permission.

## Installer features

- Installs ordinary `.apk` files.
- Installs split-package bundles from `.apks`, `.apkm`, `.xapk`, and `.zip` containers by feeding every contained APK into one Android `PackageInstaller` session.
- Accepts files from Android's document picker and from **Open with / Share**.
- Opens Android's **Allow from this source** setting when needed.
- Keeps Android's normal system install confirmation instead of trying to bypass platform security.
- Standalone installer package ID: `online.opentransformers.apkinstaller`.

## Extractor features

- Search installed applications by label or package name.
- User apps are shown by default; system apps can be included with a toggle.
- Single-file apps export as a directly usable `.apk`.
- Split-installed apps export as `base.apk` plus every split APK.
- Remembers the selected export folder using persistable document-tree permission.

## Downloads

- Stable APK Installer: `https://zqx.lat/apk/APK-Installer.apk`
- APK Installer 2.0.1: `https://zqx.lat/apk/APK-Installer-v2.0.1.apk`
- APK Extractor 1.0.1: `https://zqx.lat/apk/APK-Extractor-v1.0.1.apk`

APK Installer 2.0.1 SHA-256: `572894d3fc1b1066a2a1a6c64c30d24e1e59c3719dd350dd0d22c71f8b782f1e`

## Build

The included `build.sh` uses Android SDK command-line tools rather than Gradle. Java 8+ and Android platform/build-tools 36 are required.

```bash
ANDROID_SDK_ROOT=/path/to/android-sdk ./build.sh
```

To build the separately installable `online.opentransformers.apkinstaller` package so it can coexist with APK Extractor:

```bash
ANDROID_SDK_ROOT=/path/to/android-sdk ./build-standalone-installer.sh
```

Release signing can be supplied with the `APK_INSTALLER_KEYSTORE`, `APK_INSTALLER_KEY_ALIAS`, `APK_INSTALLER_KEYSTORE_PASSWORD`, and `APK_INSTALLER_KEY_PASSWORD` environment variables.
