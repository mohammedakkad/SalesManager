# Developer setup (task K1.6)

How to build, run and test both targets. Commands run from the repository root; on Windows use `gradlew.bat` instead of `./gradlew`.

## Requirements

| Tool | Version | Notes |
|---|---|---|
| JDK | 17 or newer | CI uses Temurin 17; 21 also works on Linux |
| Android SDK | platform 36, build-tools 36.0.0 | needed for Android and for any `:shared:*` module (they have an Android target) |
| Gradle | the wrapper (9.9.2) | checksum verified by `gradle-wrapper.properties` |

Point Gradle at the SDK with `ANDROID_HOME`, or a `local.properties` file (ignored by git) containing `sdk.dir=<path>`.
On Windows write the path with forward slashes, for example `sdk.dir=C:/Users/<name>/AppData/Local/Android/Sdk`.

## IDE

Android Studio or IntelliJ IDEA. For Compose Multiplatform previews and run configurations install the
"Kotlin Multiplatform" plugin from the IDE's plugin marketplace (not verified in this environment).

## Desktop

```bash
./gradlew --configure-on-demand :desktopApp:run
./gradlew --configure-on-demand :desktopApp:test
```

The smoke test writes the rendered screen to `desktopApp/build/reports/screenshots/app-root.png`.
On a Linux machine without a GPU or display, run the app as `SKIKO_RENDER_API=SOFTWARE xvfb-run -a ./gradlew :desktopApp:run`.

## Android

```bash
./gradlew --configure-on-demand :salesmanager:assembleDebug
./gradlew --configure-on-demand :salesmanager:testDebugUnitTest :app:testDebugUnitTest
```

The debug build talks to the Firebase project in `salesmanager/google-services.json`. For tests without it, generate the offline
fixture with `python3 scripts/generate-offline-firebase.py` as CI does; it overwrites that file, so do not commit the result.
`:admin` debug cannot be built today (see K1.7 in [progress.md](progress.md)); use `:admin:testReleaseUnitTest`.

## Shared modules

```bash
./gradlew --configure-on-demand :shared:core-model:testAndroidHostTest :shared:core-model:desktopTest
```

`commonMain` is checked by `checkCommonMainPurity` before every compilation (see [architecture.md](architecture.md)).

## Full gate (what Seller QA runs)

`scripts/qa-seller.sh` (Linux): tests, coverage gates, lint and debug assembly. Set `GRADLE_CMD=./gradlew` to use the wrapper.
The `desktop (Windows)` job runs the desktop tests on `windows-latest`.

## Firebase on desktop

A desktop build has remote access only when these four values are set, as environment variables or in
`~/.gradle/gradle.properties`, never in the repository: `DESKTOP_FIREBASE_PROJECT_ID`, `DESKTOP_FIREBASE_APPLICATION_ID`,
`DESKTOP_FIREBASE_API_KEY`, `DESKTOP_FIREBASE_DATABASE_URL`. Without them the app uses local data only.

The Windows installer, its release and signing: [windows-release.md](windows-release.md).

The contract tests of the remote layer need Java 21 and Node:

```
npm install --global firebase-tools@15.0.0
firebase emulators:exec --project demo-contract --config shared/core-remote/emulator/firebase.json "./gradlew :shared:core-remote:firebaseContractTest"
```
