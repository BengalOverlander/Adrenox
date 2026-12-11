# Adrenox | TUV — Mahindra TUV 300 Android Head-Unit Launcher

Custom landscape Android infotainment dashboard built specifically for the Mahindra TUV 300.

## Folder Structure (Upload Contents Directly to GitHub Repo Root)
```text
├── .github/workflows/build_apk.yml
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   ├── index.html
│       │   └── tuv_hero.png
│       ├── java/com/carncamp/tuvdash/
│       │   ├── MainActivity.kt
│       │   └── MediaSessionBridgeService.kt
│       └── res/
│           ├── mipmap-xxxhdpi/ic_launcher.png
│           └── values/strings.xml
├── build.gradle.kts
├── gradle/wrapper/gradle-wrapper.properties
├── gradle.properties
└── settings.gradle.kts
```

## How to Compile APK on GitHub Actions
1. Unzip this archive locally.
2. Upload **all files and folders inside `AdrenoxTUV_GitHub_Project/`** (including `.github/workflows/build_apk.yml`) directly to the **root** of your GitHub repository.
3. Go to the **Actions** tab on GitHub -> select **Build Adrenox TUV APK** -> wait for the green checkmark -> download **Adrenox-TUV-Debug-APK** from **Artifacts**.
4. Install the APK on your Android tablet, grant **Location** permission, and tap **Sync Permission** on the YT Music tile to enable Notification Access.
