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
- WiX, which writes the MSI, is downloaded by Compose; `desktopApp/build.gradle.kts` compares its SHA-256 before it is used.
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

## Signing

`:desktopApp:windowsInstaller` signs `SalesManager.exe` and then the MSI, both with a time stamp, when the environment names a certificate.
Without one it builds the same files unsigned and says so, also in the text of the release. The tool is [jsign](https://ebourg.github.io/jsign/):
it takes a key file, a card or a signing service, so another certificate means other secrets, not other code.

| Repository secret | Meaning (jsign option) |
|---|---|
| `WINDOWS_SIGN_STORETYPE` | `CERTUMCLOUD`, `TRUSTEDSIGNING` (Azure), `ESIGNER`, `SIGNPATH`, `PKCS12` ...; its presence turns signing on |
| `WINDOWS_SIGN_KEYSTORE` | the service's address or name, or a file |
| `WINDOWS_SIGN_ALIAS` | the name of the certificate there |
| `WINDOWS_SIGN_STOREPASS`, `WINDOWS_SIGN_KEYPASS` | the credentials; they reach jsign by the name of the variable, not as an argument |

- Every pull request proves the way from the certificate to an installed program: the job `MSI installer (Windows)` makes a certificate that only
  that runner trusts, and `desktop-msi-smoke.ps1 -Signed` asks Windows whether it accepts both signatures and their time stamps. The real
  certificate is never used for a pull request.
- A signature from a public authority names the publisher. It does not remove the SmartScreen warning at once: Microsoft lets that depend on
  how often a file and its publisher were seen, for EV certificates too. Only programs from the Microsoft Store start without it.
- **Decision of the owner, open:** which certificate, or the Microsoft Store. The Store signs an MSIX package itself and free of charge, but needs
  that other package format: it keeps the program's data inside the package, and the Store takes over the updates.
