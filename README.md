# HaliSaha+

Android WebView wrapper for the supplied HaliSaha+ web app. The original HTML, CSS, JavaScript, JSON and image assets are kept under `app/src/main/assets/www/` without visual redesign.

## Build APK with GitHub Actions
1. Upload the contents of this folder to a GitHub repository (the `.github` folder must be included).
2. Open **Actions** and run **Build HaliSaha+ APK**, or push to `main`/`master`.
3. When the workflow finishes, open its run and download the `HaliSahaPlus-debug-apk` artifact.
4. Extract it to get `app-debug.apk`, then install it on an Android device.

This workflow creates a debug APK for testing. A Play Store release requires a signed release build.
