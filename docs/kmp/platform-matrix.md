# Platform matrix (task K0.5)

Based on the capability map in section 3 of the [master prompt](KMP-MASTER-PROMPT.md). Keep it current: update a row in the commit that changes it.
Paths were checked by grep on commit `264b942`. "Target" names describe intent; no interface below has been designed unless the text says it exists.

Path prefixes: `core/` = `app/src/main/java/com/trader/core/`, `sm/` = `salesmanager/src/main/java/com/trader/salesmanager/`.

**Status values:** *Not started* = direction fixed by the master prompt, no code yet. *Undecided* = waits for an ADR; nothing may assume an outcome.
No desktop code is on this branch at this commit, so every desktop entry is a plan.

| Capability | Android today | Desktop (Windows) target | Target abstraction | Task | Status |
|---|---|---|---|---|---|
| UI | Jetpack Compose in `sm/ui`; RTL forced by `sm/ui/locale/AppLocale.kt` and `sm/ui/theme/Theme.kt` | Compose Multiplatform Desktop, Arabic and RTL | Shared screens in `:shared:seller-ui` | K0.4 (check), K5.2, K7 | All seller screens shared and connected (K8) |
| Navigation | `AppNavigation` passes the Android screens to the shared graph | Multiplatform navigation | Shared graph in `:shared:seller-ui` | K5.4 | Done on both |
| Database | Room, `core/data/local/db/AppDatabase.kt`: version 25, file `sales_manager.db` | Room KMP with `BundledSQLiteDriver`, `%APPDATA%\SalesManager\salesmanager.db` | Shared entities and DAOs; driver and path per platform | K3.1 to K3.3 | Not started |
| Preferences | DataStore `settings`, `core/data/local/DataStoreProvider.kt` | DataStore KMP with a file path | Shared `DataStore<Preferences>`; path per platform | K3.4 | Not started |
| Dependency injection | Koin, `sm/di/SalesManagerModule.kt` | Koin | Shared modules plus one platform module per app | K1.4 onwards | `sellerDataModule` for both, one platform module each (K8) |
| Firebase Realtime Database and Firestore | Firebase Android SDK: `core/data/remote`, `core/data/repository`, `sm/sales/outbox/FirebaseOutboxTransport.kt`, `sm/ui/settings/sessions/SessionsViewModel.kt` | `dev.gitlive:firebase-java-sdk` 0.8.6 in `desktopMain` (ADR-0002) | Remote interfaces in `:shared:core-remote` | K1.3, K4.1 to K4.4 | Not started (ADR-0002 accepted) |
| Firebase Auth | Not used by the seller; only `admin/src/main/java/com/trader/admin/ui/auth/AuthViewModel.kt` | `dev.gitlive:firebase-java-sdk` 0.8.6 in `desktopMain` (ADR-0002) | Activation interface | K1.3, K4.3 | Not started (ADR-0002 accepted) |
| Push messages | FCM, `sm/ChatNotificationService.kt` | No push; realtime listeners while open, plus tray notifications | Notification interface | K8.3 | Desktop: a notification while the app runs (K8.3) |
| Local notifications | `sm/service/NotificationService.kt`, `core/util/ExpiryNotificationHelper.kt`, workers | Tray notifications while the app runs | Notification interface | K8.3 | Tray notifications (K8.3); not verified on Windows |
| Background work | WorkManager: `core/worker/StatusCheckWorker.kt`, `sm/sales/outbox/SaleOutboxWork.kt`, `sm/worker/LowStockCheckWorker.kt`, `sm/worker/UnpaidDebtWorker.kt`, `sm/update/BackgroundUpdateWorker.kt` | Coroutine scheduler while the app runs | Scheduler interface; shared job logic | K4.5 | Not started |
| Network state | `core/util/NetworkMonitor.kt` (`ConnectivityManager`) | Not specified in the master prompt | Network monitor interface | None assigned (needed by K4.5) | Gap |
| Device identity | `core/device/DeviceFingerprintProvider.kt`; no other Kotlin file references it | Not specified in the master prompt | Fingerprint interface, if the class is kept | None assigned | Gap |
| Barcode | CameraX and ML Kit, `sm/ui/scanner/BarcodeScannerScreen.kt` | USB/HID scanner as keyboard input; camera deferred | `BarcodeScanner`, an optional part of the shared screens | K7, K8.2 | Android done; desktop: typing a code in the product search is tested, a real scanner is not verified |
| PDF | Shared engine; `AndroidPdfPageSink` writes with `PdfDocument` | Shared engine; PDFBox with Java's text shaping | `PdfPageSink`, `PdfCanvas`, `PdfTextMeasurer` in `:shared:core-pdf` | K6.1 to K6.4 | Both write files; Windows itself not verified ([ADR-0004](adr/0004-arabic-pdf.md)) |
| Charts | `SalesTrendChart` (Compose Canvas) | same component | `SalesTrendChart` in `:shared:seller-ui` | K5.5 | Decided ([ADR-0003](adr/0003-charts.md)); the reports charts moved with K7 |
| Share | Intents: `sm/util/InvoiceSharer.kt`, `sm/util/export/ExportManager.kt` | Open the file or its folder | Share/print interface | K6.3, K7 | Desktop: PDF and Excel are saved and shown in their folder, text opens WhatsApp (K8) |
| Print | `PrintManager`, `sm/util/pdf/PdfPrintManager.kt` | System print dialog | Share/print interface | K7 | Desktop: `DesktopPdfPrinter` opens the system dialog (K8); not verified on Windows |
| Backup encryption | `javax.crypto` and BouncyCastle, `sm/ui/settings/backup/BackupCrypto.kt` | Same code and same archive format | None needed: `jvmShared` | K3.6 | Not started |
| Crash reporting | Crashlytics, enabled in `sm/SalesManagerApp.kt` | Local log file in `%APPDATA%\SalesManager\logs`, no remote service | Crash/log interface | K8.5 | Desktop: `AppLog` (K8.5) |
| App update | GitHub Releases check in `sm/update/AppUpdateChecker.kt`; APK download and install in `sm/update/AppUpdateDownloader.kt` | GitHub Releases: notify and open the download page | None shared: `DesktopUpdates` in `:desktopApp` | K7, K9.4 | Done ([ADR-0005](adr/0005-desktop-updates.md)); not tried with a real release |

## Notes

- **Firebase offline cache:** `sm/SalesManagerApp.kt` calls `FirebaseDatabase.setPersistenceEnabled(true)`. Whether desktop can match it is not verified; ADR-0002 treats the desktop RTDB disk queue as unofficial.
- **Security rules:** the repository holds no Firebase rules, so what the server allows an unauthenticated client to do is not verified.
- **Database file names differ** (`sales_manager.db` on Android, `salesmanager.db` in K3.3). The files are never shared, so this is harmless, but it should be deliberate.
- **Update feed:** the Android checker reads `releases/latest` and returns no update when that release has no `salesmanager-release.apk`. So
  `release-desktop.yml` publishes `desktop-v*` releases with `make_latest: false`; never mark one as the latest by hand.
- **Gaps:** network state and device identity have no desktop entry in the master prompt. Network state needs a task before K4.5. Device identity needs one only if the unused class is kept.
- **Releases use the signing key, pull requests do not.** `release-salesmanager.yml` runs for the tags `salesmanager-v*` and `salesmanagertest-v*`,
  `release-admin.yml` for `admin-v*`: its APK is not published, download it from the run within three days. Only the job `publish` may
  write to the repository; it runs `scripts/publish-release.sh` and no build. Actions are named by their commit, not by a tag that can move.
- **Admin app:** its own platform code (`AdminMessagingService.kt`, `AdminAlertsWorker.kt`, Firebase Auth sign-in) is planned in K10.1.
