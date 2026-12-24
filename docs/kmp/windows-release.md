# The Windows installer

## What is built

`:desktopApp:windowsInstaller`, on Windows only: an x64 MSI with its own Java runtime. It installs for the current user, without an administrator, to
`%LOCALAPPDATA%\SalesManager`. The data in `%APPDATA%\SalesManager` stays when the application is removed or updated.

| Part | Where |
|---|---|
| Version, three numbers | `desktopApp` in `gradle/libs.versions.toml` |
| Runtime modules, update code, icon | `desktopApp/build.gradle.kts` |
| Arabic name, shortcuts, texts of the installer | `desktopApp/packaging/windows/` |
| Which jars go in, without unused icons and other systems' native code | `gradle/desktop-packaged-jars.gradle` |
| Installation test | `scripts/desktop-msi-smoke.ps1` |

- jpackage names the files after its `--name`, and letters outside ASCII are not safe there. So the program file is `SalesManager.exe`, and
  `main.wxs`, a copy of the JDK 17 template, gives the product and its shortcuts the Arabic name. Compare it with the template when the JDK of the
  workflows changes.
- Do not use Compose's `packageMsi`: it cannot take these templates, so its MSI has no Arabic name and no shortcuts.
- **Never change `upgradeCode`:** Windows would install the next version beside the old one.
- A name in `Arabic.wxl` that jpackage's own texts have too stops the build (LGHT0100).
- A module that is missing from the runtime shows only in the packaged application. After adding a library run
  `:desktopApp:suggestRuntimeModules`, then try `:desktopApp:createDistributable` (works on Linux too).

## Publishing a version

1. Once: add four repository secrets in GitHub (Settings, Secrets and variables, Actions): `DESKTOP_FIREBASE_PROJECT_ID`,
   `DESKTOP_FIREBASE_APPLICATION_ID`, `DESKTOP_FIREBASE_API_KEY`, `DESKTOP_FIREBASE_DATABASE_URL`.
2. Raise `desktopApp` in `gradle/libs.versions.toml` and commit.
3. Push the tag `desktop-v<version>`. `release-desktop.yml` tests, packages, installs, starts and removes the application, then publishes the MSI.

The release is published with `make_latest: false`, because the Android application looks for its update in the latest release.
Do not mark a Windows release as the latest by hand. The MSI that a pull request builds holds no real Firebase values: it is for tests only.

## Signing, later

The MSI is unsigned: Windows SmartScreen warns, and the user has to choose "More info", then "Run anyway". Buying or using a certificate needs the
owner's decision. What it would take:

1. A code signing certificate from a public authority, or a signing service such as Azure Artifact Signing. Private keys are kept in hardware or in
   the service, so there is no key file to store in GitHub.
2. In `release-desktop.yml`: sign `SalesManager.exe` after `createDistributable` and before the MSI is made, then the MSI, both with a time stamp
   (`signtool sign /fd SHA256 /tr <time stamp server> /td SHA256`), and check with `signtool verify /pa`.
3. Access for the workflow through GitHub's OpenID Connect or a protected environment, not for pull requests.

Nothing of this has been tried.
