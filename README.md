# NOXI POST

Android parcel tracker MVP. Dark UI, local parcel list, Nova Poshta tracking API integration, and GitHub Actions APK builds.

## Build APK on GitHub
1. Open the **Actions** tab.
2. Select **Build NOXI POST APK**.
3. Press **Run workflow** (or wait for the push build).
4. Open the completed run and download the `NOXI-POST-debug` artifact.
5. Extract the ZIP on Android and install the APK.

The first version includes the Nova Poshta API client. Add your own API key in app settings. Meest and Ukrposhta adapters are planned, not active yet.

## Local build
Requires JDK 17, Android SDK platform 35, and Gradle 8.9:
`gradle assembleDebug`
