# KMP migration progress

Single source of truth. Each task: checkbox, commit hash, evidence line. Split tasks are noted here.
Branch: `feat/kmp-android-desktop` (merged with `production` @ 44229d1, PRs #52/#53 included).

## Notes / deviations

- `baseline.md` supersedes the figures in section 0 of the master prompt. Test floors: JVM unit tests 1,192; `qa/pdf-verifier` 10 (10 PASS on each of API 24/28/33/35/36 in run #88); instrumented 19 executed per compose job on API 24/28/33/35/36 (20 in XML incl. 1 skipped `MinifiedSmokeTest`), R8 smoke lane on API 24/36 not verified from artifacts.
- Seller QA runs on every PR to `production` (no `paths:` or draft filter): it started on PR #54 as run #91.

- K2.1/K2.2 batch of 2026-12-22 (code at `c13d873`): `scripts/qa-seller.sh` green locally. app 285, salesmanager 884, admin 16, plus 9 per target in `:shared:core-model` (7 tests moved there from app); 0 failures; combined JVM line coverage 90.38% (was 90.30%); gates passed. Note: code moved to `:shared:core-model` is no longer inside the coverage gate (app denominator 11,111 → 10,798 lines). Device tests not run locally.
- Batch of 2026-12-22 (K0.4, K0.5, K1.1, K1.2, K1.3 spike; code at `908dff8`): `scripts/qa-seller.sh` green. Unit tests app 292, salesmanager 884, admin 16 (1,192, equal to the floor) plus 4 in `:shared:core-model`; 0 failures, 0 skipped; lint 0 errors (seller 22, admin 23 warnings); line coverage 90.30%; coverage gates passed. Device tests and R8 build not run locally.

## Tasks


### K0 — Baseline and spike (no production code changes)
- [x] K0.1 Record the baseline: test counts per module, coverage, lint, build times, APK size. Save to `docs/kmp/baseline.md`.  
  - commit: `328e3b7` (closing items `0509751`, `a89afaa`; measured on code `44229d1`) · evidence: 1,192 unit tests from XML (app 292, salesmanager 884, admin 16), 0 failures/skipped; lint 0 errors (29/22/23 warnings); line coverage 90.31%; debug APK 59,851,221 B, release R8 27,616,762 B; cold assemble 93 s; toolchain matches prompt. Seller QA #90 on PR #53 head failed on API 24 (cause not verified); #88 green.
- [x] K0.2 Generate the dependency inventory: every library mapped to KMP-ready / JVM-only / Android-only, with version and evidence link. Save to `docs/kmp/dependency-matrix.md`.  
  - commit: `813d250` · evidence: 70 catalog/BOM/imported rows + 32 candidate rows, each from Gradle module metadata of the exact version; KMP-ready 12, JVM-only 7, Android-only 31, Android-only with desktop stub 12, build-time 6, BOM 2. Blockers listed for K1.3, K5.5, K6.1; newer versions need compileSdk 37; Compose Multiplatform vs Kotlin 2.4.21 / AGP 9.5.2 not verified (K0.4).
- [x] K0.3 Generate the Android-coupling inventory per file (`android.*`, Firebase, Gson, WorkManager, PDF, CameraX, ML Kit, crypto), grouped by module and layer. Save to `docs/kmp/coupling-inventory.md`.  
  - commit: `295edc0` · evidence: 277 files inventoried; android.* 66, Firebase 26 (25 imports + 1 fully-qualified), PDF 18 (text match; only 1 imports android.graphics.pdf), WorkManager 7, CameraX/ML Kit 1, Gson 4, crypto 1 all reconcile with section 0; Firebase access model (a/b/c) written: seller never uses Firebase Auth, code-in-path isolation, no rules in repo; domain Firebase types: Merchant, ChatMessage, MerchantAdminRepository.
- [x] K0.4 Spike in a throwaway branch: an empty KMP library + `desktopApp` showing one Arabic RTL Compose screen with the bundled IBM Plex Sans Arabic font on Windows. Record the Compose Multiplatform, Kotlin and AGP versions that work. Do not merge the spike; write ADR-0001 (module layout and plugins).  
  - commit: `d284515` · evidence: local throwaway branch `spike/k0.4-desktop` (not pushed); works with Compose Multiplatform 1.11.1, Kotlin 2.4.21, AGP 9.5.2, Gradle 9.9.2, compileSdk 36; 1.12+ needs compileSdk 37; Arabic RTL screen with IBM Plex checked on Linux (Xvfb). **Windows run: not verified** (no Windows machine), so K1.4 must confirm it.
- [x] K0.5 Write `docs/kmp/architecture.md` (the target diagram above), `docs/kmp/platform-matrix.md` and `docs/kmp/adr/README.md`.  
  - commit: `00600b0` · evidence: `architecture.md`, `platform-matrix.md`, `adr/README.md`; repo claims grep-checked on `264b942`. Conflicts found for later tasks are listed in `architecture.md`: `Product` imports `AppNumberFormat` (module cycle, K2.2/K2.4), several models import `java.*` (K2.2), `PdfPageSink` exposes `android.graphics.Canvas` (K6). Mermaid rendering not verified.
- [x] K0.6 Arabic report to the owner, plus the list of decisions needed: K1.3, K5 charts, K6.1 PDF.  
  - report delivered to the owner in the working session on 2026-12-22. Decisions: K1.3 decided (ADR-0002); K5.5 charts and K6.1 PDF stay open until their spikes.

### K1 — Build foundation
- [x] K1.1 Add Compose Multiplatform, KMP and Room KMP versions to the catalog (no usage yet). Build green.  
  - commit: `6bec439` · evidence: catalog only, no module uses the entries; `:app:compileDebugKotlin` green; the same coordinates resolved, compiled and passed the AAR metadata check with compileSdk 36 in the K0.4 spike.
- [x] K1.2 Create an empty `:shared:core-model` KMP module (android + desktop targets, `jvmShared` hierarchy). CI compiles it.  
  - commit: `908dff8` · evidence: `:shared:core-model:testAndroidHostTest` 2/2 and `:shared:core-model:desktopTest` 2/2 (same two wiring tests on both targets); `checkCommonMainPurity` rejected a file with `java.*`, `System.`, `String.format`, `Math.` and Firebase use, and accepted a clean one. CI compiles and tests the module through `scripts/qa-seller.sh` (Seller QA); CI run not verified yet. Adds 4 test executions (floor: Android 1,192 + shared 4).
- [x] K1.3 **Decision (stop and ask):** the desktop Firebase strategy. Evaluate with a spike:  
  - **Owner approved option (c) on 2026-12-22** with the ADR's three conditions; rules text, `merchants/{id}` keying, App Check and API-key restriction still pending from the owner. commit: the commit titled "docs(kmp): K1.3 ADR-0002 desktop Firebase strategy (proposed)" (hash backfilled later) · evidence: ADR-0002 recommends option (c), `dev.gitlive:firebase-java-sdk` 0.8.6 in `desktopMain` only; 18/18 checks with the app's own remote classes against the local emulator on Linux. Windows, the real rules and packaging not verified. Owner inputs are listed in the ADR.
- [x] K1.4 Add a `desktopApp` module with `main()`, an empty window titled "مدير المبيعات", RTL, the app icon, and Arabic font resources. `./gradlew :desktopApp:run` works.  
  - commit: `40fc2ad` · evidence: `:desktopApp:test` 2/2 (resources packaged; title drawn on the right half); `:desktopApp:run` showed the window under Xvfb on Linux with IBM Plex Sans Arabic. Fonts are copied from `salesmanager/res/font` at build time, not duplicated. Window title bar and taskbar icon not visible without a window manager: not verified.
- [x] K1.5 CI: add a `windows-latest` job that compiles desktop and runs desktop tests (no packaging yet). Linux jobs unchanged.  
  - commit: `c1c0d18` · evidence: job `desktop (Windows)` added to `seller-qa.yml`; Linux jobs unchanged. CI: `desktop (Windows)` job succeeded on `c1c0d18` (run 51028456518, `windows-latest`, JDK 17): `:desktopApp:test` and `:shared:core-model:desktopTest` executed. The rendered screenshot is in artifact `desktop-windows-reports`; not viewed by eye yet.
- [x] K1.6 Docs: `docs/kmp/developer-setup.md` (JDK, running desktop and Android, IDE plugin).  
  - commit: the commit titled "docs(kmp): K1.6 developer setup" (hash backfilled later) · evidence: `developer-setup.md`; desktop, shared and Android commands were run on Linux. Windows commands and the IDE plugin not verified.

- [ ] K1.7 **Proposed, needs owner approval:** make `:admin` debug buildable (today `:admin:assembleDebug` fails in `processDebugGoogleServices`: no client for `com.trader.admin.debug`). Options: Context: `:salesmanager` also has `debug { applicationIdSuffix = ".debug" }` (`salesmanager/build.gradle.kts:41`, plus `.test` for staging at line 45) and it builds, because `salesmanager/google-services.json` already has clients for `com.trader.salesmanager.debug` and `.test`; `admin/google-services.json` has none for `.debug`. Options: (a) add a `com.trader.admin.debug` Android app to the Firebase project and update `admin/google-services.json` (owner action, touches Firebase config); (b) drop `applicationIdSuffix = ".debug"` in `admin/build.gradle.kts:32` (changes the debug applicationId, so it no longer installs beside release). Not started.  
  - commit: _pending_ · evidence: _pending_

### K2 — Domain models to commonMain (smallest pieces first)
- [x] K2.1 Move plain enums and value types (`PaymentType`, `UnitType`, `WeightUnit`, `SyncStatus`, `StockLevel`, ...) one file per commit. Keep the old package names (no import churn) unless the ADR says otherwise.  
  - commit: one "refactor(kmp): K2.1 move <name>" per type, ending `fb1ea78` (see git log) · evidence: all plain enums of `domain/model` are in `:shared:core-model`; batch run below.
- [x] K2.2 Move data classes without platform types (`Customer`, `Transaction`, `Product`, `ProductUnit`, `InvoiceItem`, ...) in batches of at most 5 files. Move their pure unit tests to `commonTest`.  
  - commit: the three "refactor(kmp): K2.2 move ..." commits, then `Product` with K2.4 · evidence: all data classes of `domain/model` are in `commonMain`; `ReturnItemTest` and `ProductStockTest` moved to `jvmSharedTest` (they use JUnit) and run on Android and desktop.
- [x] K2.3 `Merchant` and `ChatMessage`: replace Firebase `Timestamp` in the **domain** with epoch millis (or kotlinx-datetime `Instant`). Convert at the Firebase mapping layer only.  
  - commit: "refactor(kmp): K2.3 ..." · evidence: domain times are epoch millis; Firestore still stores `Timestamp` (`FirebaseTime.kt`, `FirebaseTimeTest`); unit tests of app, salesmanager and admin passed. Sub-millisecond precision is dropped when a merchant document is rewritten. Not checked against a live project.
- [x] K2.4 Move the pure parts of `AppNumberFormat` to commonMain (digit mapping, parse/normalise, isolates).  
  - commit: "refactor(kmp): K2.4 ..." · evidence: pure rules in `commonMain` (`DigitText`); `AppNumberFormat` (uses `java.util.Formatter` and `SimpleDateFormat`) moved unchanged in API to `jvmSharedMain`; its test runs on Android and desktop. `ProductUnit.displayQuantity` (no callers) became an extension in `jvmSharedMain`.
- [x] K2.5 Move `MerchantContext` and the repository interfaces to `:shared:core-domain`. Android keeps its implementations for now.  
  - commit: "refactor(kmp): K2.5 ..." · evidence: new `:shared:core-domain` holds `MerchantContext` and all repository interfaces (and `ValidationResult`, which `ActivationRepository` returns; package name kept); implementations stay in `:app`. Full `scripts/qa-seller.sh` green locally: app 276, salesmanager 884, admin 16, shared 20 per target, 0 failures; combined line coverage 90.43%; gates passed. Device tests not run locally.

### K3 — Data layer
- [x] K3.1 Room KMP on Android first: add the KMP Room setup and keep the **same schema JSON** (diff must be empty). Run all migration tests. **Stop and ask** if the schema hash would change.  
  - commit: "build(kmp): K3.1 ..." · evidence: `androidx.room` Gradle plugin in `:app`; `:app` unit tests with `--rerun-tasks` passed; SHA-256 of schema files 22–25 unchanged.
- [x] K3.2 Move entities, then DAOs (in batches), to `:shared:core-data` commonMain. Room tests run in `jvmShared` tests (in-memory, bundled SQLite driver).  
  - commit: the four "refactor(kmp): K3.2 move ..." commits · evidence: all 15 entity files and 15 DAOs are in `:shared:core-data` commonMain, packages unchanged; `AppDatabase` stays in `:app` until K3.3. Full `scripts/qa-seller.sh` green on the second run; the first run failed once in `MerchantIsolationTest.inventorySessionsStartUnderTheNewMerchant` (reads the table once right after an async start). That test then passed 6 of 6 isolated runs both with and without the move. Room tests still run in `:app` (Robolectric); in-memory `jvmShared` tests come with K3.3.
- [x] K3.3 Create the desktop database: file path in `%APPDATA%\SalesManager\salesmanager.db`, created on first run. Test that it opens, migrates and closes.  
  - commit: "feat(kmp): K3.3 ..." · evidence: `AppDatabase` is in `:shared:core-data` commonMain; the 24 Android migrations are in androidMain with identical SQL strings (compared by script); schema files moved to `shared/core-data/schemas`, SHA-256 unchanged. `DesktopDatabaseTest` 3/3 (create with initial rows, reopen, directory per OS); `:desktopApp:run` on Linux created the file. Windows: by the CI job. `UnpaidDebtWorkerRoomTest` now stubs the factory with `mockkStatic` (it is an extension now); assertions unchanged. Full `scripts/qa-seller.sh` green: app 276, salesmanager 884, admin 16. **That commit was broken on a clean checkout:** `.gitignore` hid the moved schema files, so CI failed every migration test (the local run used stale outputs). Fixed by the "fix(kmp): restore the exported Room schemas" commit; verified with the full suite in a fresh worktree. Code in `:shared:*` had dropped out of the coverage gate (`:app` lines 11,111 before K2, 3,253 after K3.3). Fixed next with the owner's approval ("ci(coverage)" commit): the Android classes of the shared modules and the data of their host tests are in `:app`'s reports again (11,118 lines, 81.05% project-local, floors unchanged). Desktop-only code (`desktopMain`) is not measured.
- [x] K3.4 DataStore: KMP DataStore with platform file paths. Migrate the `appDataStore` provider, and keep the Android file name so existing users keep their settings.  
  - commit: "feat(kmp): K3.4 ..." · evidence: the Android provider moved unchanged (same file name and JVM class) to `:shared:core-data` androidMain; desktop store in the user data directory, `DesktopDataStoreTest` passes. Full `scripts/qa-seller.sh` run from a clean worktree of the commit. No desktop code reads settings yet.
- [x] K3.5 Move repository implementations that only touch Room/DataStore to commonMain, one repository per commit. Keep the merchant-isolation tests green and move them too.  
  - commit: "feat(kmp): K3.5 add AppDatabase.inTransaction" and one "refactor(kmp): K3.5 move <name>" each · evidence: moved `DashboardAnalytics`, `Reports`, `LowStockAlert`, `Inventory`, `LowStockSettings` repositories and `ActivationMerchantContext`; desktop tests run them on a real database, including merchant isolation for inventory. The other repositories use Firebase services directly and move after the remote interfaces (K4.1). `MerchantIsolationTest` (Android, DI based) stays in `:salesmanager` and passes.
- [x] K3.6 Crypto/backup: move it to `jvmShared` (javax.crypto + BouncyCastle). The archive format must stay byte-compatible: an Android backup must restore on desktop and vice versa (test).  
  - commit: "feat(kmp): K3.6 ..." · evidence: `BackupCrypto`, `BackupPayload`, `BackupMigrator`, the ZIP/JSON codec and the database collect/restore logic are in `:shared:core-data` jvmSharedMain (packages unchanged); `BackupManager` keeps its API on Android. A backup exported by the Android code **before** the move restores on desktop (`DesktopBackupTest`), and a desktop export restores on Android (`DesktopBackupRestoreTest`). Desktop checks ran on Linux and in the Windows CI job; on a physical device and with a large real backup: not verified. No desktop UI for backup yet.

### K4 — Remote layer (after K1.3 approval)
- [x] K4.1 Define the remote interfaces in commonMain (activation, merchant status, sync, chat, products, outbox transport) from the current classes, signatures only.  
  - commit: "feat(kmp): K4.1 ..." · evidence: `ActivationRemote`, `SyncRemote`, `ProductRemote` (core-domain commonMain, no Firebase types) and `OutboxTransport`/`RemoteDelivery` (core-data commonMain) are implemented by the current Android classes, so the compiler checks the signatures; `ChatService` implements the existing `ChatRepository`; merchant status already has `MerchantStatusRepository`. Left out: `fetchMerchantActivationData` (returns a Firebase type, no callers) and the admin-only `MerchantAdminService`.
- [x] K4.2 Move the Android Firebase implementations to `:shared:core-remote` jvmSharedMain (per ADR-0002, not androidMain), unchanged.  
  - commit: "feat(kmp): K4.2 ..." · evidence: `FirebaseSyncService`, `ProductFirestoreService`, `ChatService`, `SellerRealtimeRecovery`, `FirebaseTime`, `FirebaseOutboxTransport` and `ConditionalProtocol` moved with their packages; the only edits are dropping the unused `androidx.work.await` import and making three helpers public. The same sources compile for Android (Firebase BoM 35.2.0) and desktop (`firebase-java-sdk` 0.8.6); the desktop side is compiled only, never run. `MerchantAdminService` (admin only) and the repositories that call Firebase stay in `:app`.
Gate before K4.3 (ADR-0002, condition 3): **met**, `firebaseContractTest` passed on Windows CI (commit `3108c8e`).

- [x] K4.3 Desktop implementation according to ADR-0002, one service per task:  
  - commits: "feat(kmp): K4.3 ..." (two) · evidence: desktop start-up in `DesktopFirebase` (persistent folders under the app data directory, identifiers from the build environment); merchant status, customer, payment method and employee repositories and `OutboxDispatcher` are shared; contract tests of the app classes against the emulators cover activation, merchant status, catalog, transaction sync, outbox and chat on desktop. ADR-0002 condition 2: customer and payment method writes are confirmed before a row counts as synced, and resent by their own merchant (`RemoteWriteJournal`). **Not covered:** the contract tests run on the desktop JVM only (the Android build of the same source is covered by the existing mock-based tests, not against an emulator); `ActivationRepositoryImpl` and the other repositories stay in `:app`, and no desktop screen uses the remote layer yet; a real Firebase project has not been contacted.
- [x] K4.4 Merchant isolation on desktop: port `MerchantIsolationTest` so it runs for both targets.  
  - commit: "test(kmp): K4.4 ..." · evidence: `MerchantIsolationContractTest` runs four isolation scenarios with the shared repositories on the desktop database and the emulators; `MerchantIsolationTest` still runs unchanged for Android. **Not ported:** its two view-model scenarios (session management, automatic deactivation), until K5.
- [x] K4.5 Desktop background work: a scheduler service that replaces WorkManager jobs while the app runs (outbox dispatch, status checks, unpaid-debt reminder). One job per commit, with tests.  
  - evidence: `DesktopOutboxJob`, `DesktopStatusJob`, `DesktopDebtReminderJob` with desktop tests; `runBackgroundJobs` in :desktopApp; the drain loop, the atomic sign-out and the reminder texts are now shared with the Android workers. Differences from Android: nothing runs while the application is closed; the reminder keeps its last run time and fires at the next start if due; a notification cannot be clicked through to the customer. **Not verified:** tray notifications on a real Windows desktop. Sending and status checks stay idle until desktop sign-in exists (K7). Two running instances of the app are not prevented (K8).
  - commit: _pending_ · evidence: _pending_

### K5 — Shared presentation
- [ ] K5.1 Move to commonMain:  
  - commit: _pending_ · evidence: _pending_
  - in progress: 24 of 28 view models are in `:shared:seller-ui`, one commit each. Nineteen are in commonMain. Five are in jvmSharedMain, because they use `java.util.Calendar`, `AppNumberFormat` or name-based UUIDs: StockReports, Home, DayTransactions, InvoiceItems, AddEditTransaction. They see interfaces only: `SaleActions`, `SyncStatusSource`, `PendingSync`, `ConnectivityStatus`, `SessionRepository`, `PendingMessageRepository`. The invoice draft is read and written with Gson instead of `org.json` (`InvoiceDraftJsonTest`). Most view-model tests still run in :salesmanager; coverage of the module is reported there.
  - remaining: Reports needs the PDF engine (K6); Backup, Export and AppUpdate use Android files, sharing or installation (K6, K8, K9).
- [x] K5.2 Theme, colors, typography: move them to `:shared:seller-ui` and load the font with Compose resources. Keep `AppLocale`/RTL behaviour, and keep `LocalLayoutDirection` RTL on both targets.  
  - commit: "feat(kmp): K5.2 share the theme, colors, typography and font" · evidence: colors, schemes, tokens, typography, `SalesManagerTheme` and `AppLocale` are in `:shared:seller-ui`; the four font files exist once, as Compose resources (seen in the APK's assets), and the PDF engine reads the same files (`PdfLayoutRenderTest`). The stored appearance is behind `ThemeSettings`; Android keeps its `SalesManagerTheme(context)` entry, so screens and theme tests are unchanged. The desktop window uses the shared theme, right to left (`AppRootSmokeTest`). No androidx version changed in the seller's release classpath.
- [x] K5.3 Strings: move `strings.xml` entries used by moved screens to Compose Multiplatform resources. The 1,106 hard-coded literals stay as they are (out of scope), unless a moved file needs them.  
  - commit: "feat(kmp): K5.3 share the seller's strings" · evidence: 77 of 122 entries moved to `:shared:seller-ui` Compose resources, ahead of their screens, so that the screens move without text changes. `app_name` (manifest) and the 44 `backup_*` entries stay in Android resources: `BackupViewModel` reads them through `Context` until its own task (K6/K8). Counts and relative times are now formatted with `AppNumberFormat` before they enter the text, because Compose resources do not localize digits; they now follow the digit setting. `BoxesViewModel` moved to commonMain (24 of 28 view models of K5.1); its error is a type that the screen turns into text, and the saved adjustment note is unchanged (`CashBoxCommandJourneysUiTest`, `BoxesReasonTextTest` on desktop).
- [x] K5.4 Navigation: move the navigation graph to multiplatform navigation. Android deep links and pending navigation keep working.  
  - commit: "feat(kmp): K5.4 share the navigation graph" · evidence: `SellerNavHost` in `:shared:seller-ui` commonMain owns all 28 routes, their arguments, the bottom bar, the start-up gate, the account alerts and pending navigation. Screens are still Android files, so each platform supplies them through `SellerScreens` (`AndroidSellerScreens` today, desktop with K7). `AppNavigation` keeps its signature, and the Android navigation tests pass unchanged. Notification extras keep their values (`PendingNavigation`); the manifest has no URI deep links. `SellerNavHostTest` runs the graph on desktop: tabs, pending destination, arguments, invoice draft round trip, disabled merchant. Route encoding is checked against Android's `Uri.encode`. No androidx version changed in the seller's release classpath.
- [x] K5.5 Charts: decide (ADR-0003) between a multiplatform Vico version and a shared Canvas chart. The chart pixel test must keep passing on Android.  
  - commit: "feat(kmp): K5.5 draw the sales chart with shared Canvas code" · evidence: both options were built and compared (ADR-0003); the owner chose the shared Canvas chart. `SalesTrendChart` replaces the only Vico chart and Vico is removed. `DashboardChartNativeUiTest` (pixels, descriptions, theme change) passes unchanged on Android; `SalesTrendChartTest` checks the desktop drawing, also with a negative day, one day and no days; `ChartAxisTest` checks the axis. Not verified: frame times on a device.

### K6 — PDF on desktop
- [x] K6.1 **Decision spike (ADR-0004):** how the desktop renders Arabic PDF with correct shaping and bidi. Evaluate:  
  - commit: `e97be58` · evidence: ADR-0004, accepted by the owner: PDFBox with Java's text shaping. In the spike the unchanged verifier passed 10/10 on desktop files and the layout logs equalled Android's for 13/13 documents.
- [x] K6.2 Move the PDF layout engine (design tokens, components, pagination, layout log) to `:shared:core-pdf` commonMain behind `PdfPageSink`.  
  - commit: `030a536` · evidence: design, components, pagination and layout log are in `:shared:core-pdf` commonMain; the three documents are in jvmSharedMain because `AppNumberFormat` uses Java formatting. Android keeps `PdfDocument` and `StaticLayout` behind `PdfCanvas` and `PdfTextMeasurer`. The 19 pages that `PdfLayoutRenderTest` draws are byte-identical before and after the move. Tests changed only in imports, the logo wrapper and the bitmap sink. `SharedPdfDocumentsTest` runs the documents on both targets with a fake text engine.
- [x] K6.3 Desktop sink and save dialog ("حفظ PDF" to Documents, then open the folder).  
  - commit: `f99bb9d` · evidence: `DesktopPdfPageSink` writes all 13 test documents; the unchanged `qa/pdf-verifier` passes 10/10 on them. 736 paragraphs have the same lines and heights as on Android with hinting off (corrected in K6.4). `PdfSaver` opens the system dialog "حفظ PDF" in Documents, replaces a file only when the new one is complete, and opens the folder. No screen calls it yet (K7). Not verified: the dialog, the folder and the fallback fonts on a real Windows PC, Acrobat, printing.
- [x] K6.4 Run all PDF tests (statement > 25 rows, invoice, monthly report) on both targets. Compare Android and desktop page counts and layout logs; they must be identical.  
  - commit: `ea714da` · evidence: `PdfLayoutTests` runs on both targets; page counts and block positions of 13 documents are identical (`testing/pdf/layout-reference.tsv`, 353 lines). The verifier passes 11/11 on the desktop's files, with a new page count check that also runs on every device lane. The 19 Android page images are byte-identical to before. Open for the owner: text in other documents can wrap differently, because Android rounds letter widths (ADR-0004, result of K6.4).

### K7 — Screens to commonMain (one screen per task, smallest first)

Every screen takes its view model from the platform (`SellerScreens`), so the shared code knows no injection library.
Files that use Java formatting (`AppNumberFormat`) are in jvmSharedMain, the others in commonMain. The desktop opens the
screens only in tests until the whole set has moved.

| Screen | Commit | Stays on the platform | Desktop test |
|---|---|---|---|
| Settings | `5c9a2f8` | alert schedule (WorkManager), toast after copying, updating the APK | `SettingsScreenTest` |
| Payment methods | `2cea507` | nothing | `PaymentMethodsScreenTest` |
| Customers: list, details, add/edit | `7327a42` | details: dialer, WhatsApp, the statement file with its share sheet | `CustomerScreensTest` |
| Products: list, details, add/edit | `ea1120e` | camera scanner (optional `BarcodeScanner`; no scan button without it), the Excel file with its share sheet | `ProductScreensTest` |
| Invoice items | `c7a63f6` | camera scanner | `InvoiceItemsScreenTest` |
| Sales: list, details, add/edit; returns | `0fe3fe5` | details: the PDF file with its share sheet, the print service, the invoice as WhatsApp text | `SaleScreensTest` |
| Debts; day transactions; cash boxes | `eb2578e` | cash boxes: the error toast | `MoneyScreensTest` |
| Stock count; stock reports | same commit | nothing | `StockScreensTest` |
| Activation; employees; sessions | same commit | nothing | `AccountScreensTest` |
| Chat; home | same commit | chat: the back button | `HomeAndChatScreensTest` |
| Reports | `2b8849e` | the Excel and PDF files with their share sheet, the print service | `ReportsScreenTest` |
| Backup | same commit | `BackupViewModel` and `BackupManager`: file picker, share sheet, toasts | `BackupScreenTest` |
| Splash, blocked | K5.4 | nothing | `StartScreensTest` |

- Settings: the age of the last backup now follows the digit setting, like the other counts (K5.3). On the desktop the
  low stock alert is stored but nothing sends it yet (K8.3), and copying the merchant code shows no message (K8).

- `RecompositionGuardTest`: the allowed name `AddEditTransactionScreen` became `AddEditTransactionContent`, because the
  function was renamed; every limit is unchanged.
- The backup page texts moved to the shared resources; the messages of `BackupViewModel` stay in the Android ones. The two
  Android tests that read the moved texts now take them from the shared resources; what they check is unchanged.

- [x] move it with its components, without changing behaviour;  
  - commit: see the table · evidence: the table above
- [x] Android: its UI tests stay green (they still run on Android);  
  - commit: see the table · evidence: the tests named after each screen, plus the full Android suite
- [x] desktop: one smoke test (the screen opens, RTL, no crash);  
  - commit: see the table · evidence: the desktop tests in the table, with pictures checked by eye
- [x] keep its accessibility labels and its recomposition guard if it has one.  
  - commit: see the table · evidence: labels moved with the code; `RecompositionGuardTest` and `IconButtonAccessibility` tests pass

### K8 — Desktop app experience
**Wiring first.** The desktop had screens without data and data without screens. Now `sellerDataModule` (`:shared:core-remote`)
builds the repositories, sale commands and synchronization for both applications (`60687fb`, `6767d45`), and
`DesktopSellerScreens` connects all routes of the shared graph. Files, printing, Excel, backup and one database per merchant:
`838a6f1`. `SellerAppTest` runs the application without a server: a sale goes from the form into the database and the outbox.

- [x] K8.1 Window: minimum size, remembered size and position, title, icon. Use the existing `WideScreenContainer` for wide windows.  
  - commit: "feat(kmp): K8 the desktop application with the real screens, keyboard, scanner, tray, single instance and log" · evidence: `WindowMemory` with `ApplicationTest` (restored place, maximized, a screen that is gone); 420 x 600 at least; the content is at most 840 dp wide, the limit of `WideScreenContainer`, which itself stays in `:app`. Seen running on a virtual Linux screen
- [x] K8.2 Keyboard: shortcuts for the main actions; Tab order; Enter submits forms; a USB barcode scanner fills the active product search.  
  - commit: same · evidence: Ctrl+N new sale, Ctrl+L sales, Ctrl+comma settings, Ctrl+1 to 5 the tabs; ignored while a form is open, so that nothing typed is lost. Esc goes back (Compose's own window handling, checked in a real window). Enter submits the sale, customer, product, opening balance and backup password forms, not a cash box adjustment. A scanned code acts like the Android camera's: it opens the product, adds the line or fills the barcode, and never lands in a focused price field. `KeyboardInputTest`, `SellerAppTest`. Tab uses Compose's own order, without a test. **Not verified:** a real scanner
- [x] K8.3 System tray and notifications (chat messages, sync failures, low stock) while the app runs.  
  - commit: same · evidence: `notifyAboutChat`, `notifyAboutFailedSync`, `DesktopLowStockJob` (once a day from the chosen hour, three days' pause per product as on Android) with tests. **Not verified:** the tray itself; the virtual screen has none
- [x] K8.4 Single instance (a second launch focuses the window). Graceful shutdown flushes the outbox.  
  - commit: same · evidence: `SingleInstance` (file lock, loopback call with a token), test plus two real processes: the second ended with 0, the first stayed. At the end the outbox gets five seconds to send; the rest stays queued. **Not verified:** the flush against the real server, the restart after signing in as another merchant
- [x] K8.5 Logging to `%APPDATA%\SalesManager\logs` with rotation. No secrets or personal data in logs (test).  
  - commit: same · evidence: `AppLog`, 5 files of 512 KB. Exception messages are not written, only types and places, because messages can hold names or codes; tested with both

- Moving `ActivationRepositoryImpl` changed one line of `ActivationImportIntegrityTest`: the type argument of
  `getApplicationContext` is now written out. What it checks is unchanged.
- A build without the four `DESKTOP_FIREBASE_*` values (desktopApp/build.gradle.kts) says so in Arabic instead of signing in.

### Size, speed and build time (owner request, December 2026)
| Measured | Before | After | How |
|---|---|---|---|
| Seller release APK, unsigned | 27,574,347 bytes | 14,823,774 bytes (-46%) | native libraries compressed, two languages instead of all, unused library sources left out, Firebase Auth and Remote Config only where they are used (Auth in `:admin`); one APK for every device as before, so the updater of installed versions keeps working |
| Reports page, one recalculation of 20,000 sales, server JVM | 6.4 ms (first 28.8 ms), on the main thread | 3.6 ms (first 17.2 ms), off the main thread | dates are formatted once per day; the resulting state is identical, compared as text for four selections |

- `baseline-prof.txt` has the application's start-up and main pages compiled at installation. Its effect was **not measured**: that needs a phone.
- Gradle's build cache and parallel modules are on.
- Android unpacks compressed native libraries at installation, so the installed size falls less than the download.
- Leaving out the x86 and x86_64 libraries would save about 5 MB more, but removes those devices: owner's decision.
- The blocked page is now centred in a wide window.
### K9 — Windows packaging and release
- [x] K9.1 Compose Desktop native distribution: MSI (x64), bundled runtime, Arabic app name, icon, version from the catalog.  
  - commit: `b4785ec`, `b0bdd10` · evidence: `:desktopApp:windowsInstaller`; version `desktopApp` in the catalog. The packaged application with its own runtime was started on Linux (sign-in page, database created). Installed size there 254 MB -> 175 MB: unused icons, other systems' SQLite code and other languages of the runtime left out
- [x] K9.2 CI on `windows-latest`: build the MSI as an artifact on every PR, and install it silently plus launch a smoke test.  
  - commit: `ebdfea1` · evidence: job `MSI installer (Windows)` with `scripts/desktop-msi-smoke.ps1`: files, Arabic name and shortcuts, window, database, normal end, removal with the data kept. The MSI is an artifact with invented Firebase values. Passed on `windows-latest` in run 51595276738: MSI 89.8 MB, installed 151.6 MB, no error in the log. **Not verified:** a merchant's own computer, the update over an older version, and how SmartScreen warns
- [x] K9.3 Release workflow: attach the MSI to a GitHub Release on tag `desktop-v*` (unsigned).  
  - commit: `178776b` · evidence: `release-desktop.yml`, `make_latest: false`; signing described in [windows-release.md](windows-release.md). **Not verified:** no tag was pushed; it needs four repository secrets first
- [x] K9.4 Desktop update check: compare the latest GitHub Release, notify, and open the download page.  
  - commit: `31d332e` · evidence: `DesktopUpdates`, ADR-0005, `DesktopUpdatesTest`, `SellerAppTest`. **Not verified:** against a real `desktop-v*` release

### Seller redesign (owner request, 24 December 2026)
The master prompt lists "redesigning the UI" as out of scope. The owner asked for it, saw a mock-up and approved it, so this
part of the prompt is overridden for the seller application. Business rules, calculations, stored data and features are unchanged,
and K10.1 waits until this is done.

Rules of the design, written once in `ui/theme` and `ui/components/Ledger.kt`:
- One green for money received and for the main action; red only for debts and deleting; amber only for warnings and low stock.
- Money that is not paid yet is hatched, everywhere: the split bar, the debt panels, the mark on the splash screen.
- Lists are rows inside one panel, with thin lines between them. No gradients, no shadows, no tinted card per value.
- One main action per page. On a page that is read it is a floating button (`AddFab`), which shrinks while the list is read
  downwards; in a wide window it stands beside the title (`HeaderAdd`). A button that saves a form stays docked at the bottom
  (`BottomActionBar`). Everything that is touched is at least 48 dp high.
- In a wide window: navigation at the side, and two columns where a page has two parts (sale form, reports).
- Movement only where it says something. The splash mark is drawn hatched and then fills; each welcome page has one short scene;
  the split bar moves to its new share. The entrance animation of every row and the growing charts were removed.
  With animations switched off in the system, everything stands in its final state at once.

New: a three-page welcome shown once per installation (`WelcomeSettings`, a DataStore flag, no schema change), and `LocalDarkTop`,
by which a page asks the Android host for light status bar icons.

Found after the first push: two device tests still scrolled to the save button that is docked now, and looking into it showed that
docked buttons did not keep clear of the Android system buttons and the keyboard (the window is drawn edge to edge). Fixed in
`BottomActionBar`, the side navigation and the money column of the sale form; `DockedActionInsetsUiTest` fails without the fix.
Not verified on a real phone: the contrast of the status bar icons and the Android 12+ launch screen.

Limits: on an Android tablet the page is still the centred column of 840 dp.

After the owner tried test build 1.3.0 on a phone (24 December 2026):
- **Start.** The splash was over before the first page of a cold start was laid out, so only the check of the account was seen.
  Android 12+ now plays the mark itself (`drawable/launch_mark.xml`, kept until it is complete by `letLaunchMarkFinish`); before
  that, and on desktop, `playIntro` never lets one long frame skip the movement.
- **Check of the account.** An account that the server confirmed within the last 7 days on this device (`ConfirmedAccount`) opens
  at once and is asked about in the background; a disabled, expired or deleted one is still closed by that answer, and must wait
  for the server at the next start. Without a connection the account now opens within these 7 days; before, it was sent to the
  sign-in page. Being offline does not prolong the 7 days, and neither does setting the clock back.
- **Saved files.** "Saved to the downloads" with a button that opens the file (`SavedFileMessage`, `DesktopActions`).
- **Customers** are added and changed in a sheet over the page (`FormSheet`, `CustomerFormSheet`; a dialog in a wide window). The
  two routes for it are gone.
- **Debts** show their ages with the limits of the reports, the oldest debt, sorting, search from six customers on, and a
  WhatsApp reminder that the merchant still sends. The amounts come from the same query as before.
- **Icon.** `docs/design/app-icon.svg` is the source of the Android (also themed) and Windows icons. The admin icon is unchanged.

Not verified: the launch screen, the icon and opening a saved file on a real phone.

### Limited free use (owner request, 25 December 2026)

The page of the activation code has a second button, "free use". It opens a page with the limits per day, week and month and with
what is included; free use starts from there, without a code and without a connection.

- **Limits.** 10 new sales a day, 50 a week, 150 a month: `FreePeriod` in `FreeUse.kt`, the only place to change them. Changing a
  sale, collecting a debt and returns are not limited.
- **Counting** (`FreeQuotaImpl`). From the journal of sales (`sale_outbox`), so deleting a sale gives nothing back; every sale from
  the start of the period on counts, so neither does setting the clock back. The week starts on the same day as in the reports.
  The limit is checked where the sale is written, in the same transaction (`SaleCommands.allowNewSale`), and once more before the
  form opens.
- **Needs a code** (`PaidFeature`): reports, PDF/Excel/printing, cash boxes, stocktaking, synchronization between devices, backup,
  support. `SellerNavHost` puts the locked page in the place of these pages whichever way leads to them; exports are stopped by
  `Plan.use`. The entries stay visible with a lock.
- **No account.** The identity is `FreeUse.MERCHANT`, never a code. Each remote class answers for it on the device.
  `FreeUseRemoteTest` calls every function of the remote interfaces with mocks that fail when Firebase is asked for anything, so a
  function that is added later is covered too. No change to the Room schema.
- **Own database**, through the same gate that separates merchants. Free use never takes over rows whose owner is not known.
- **Cash boxes** that were made before anyone signed in are given to free use (`CashBoxDao.claimUnused`): for an account the server
  sends them, here nothing would.

Owner request, 26 December 2026:

- **The data moves into the account of the code** (`FreeDataMoveImpl`), if that account is still empty, on the device and on the
  server. The server gets everything first (`uploadCatalog`, then the sales, customers and money in one write), then the database
  of the account gets the same rows, marked as synced. A move that was interrupted is recognised by its own rows and finished. If
  the server cannot be asked, nobody is signed in and the code can be entered again. An account that has data is left as it is;
  the free data then stays in its own file. Contract tests against the emulator: `FreeDataMoveContractTest` (4), one of them signs
  a second device in and compares.
- **Free users are registered** (`FreeRegistrationImpl`, `FreeUserService`): `free_users/{device}` in the Realtime Database, with
  the name of the shop, the kind of device, the version and the number of sales of each of the last 35 days. Nothing else is sent,
  and the page of free use says so. The key is a SHA-256 of an identifier that survives clearing the application's data
  (`DeviceIdentity`: ANDROID_ID, or the machine id of Windows). The first start asks the server once, so that a device that used up
  its sales gets no new ones; after that free use works without a connection. The admin app shows them ("free users"), those that
  reached a limit first. Contract tests: `FreeUserContractTest` (4).
- **Rules.** `free_users` needs a rule of its own on the live project (emulator version: `shared/core-remote/emulator/
  database.rules.json`). Until it is published the server refuses the path and free use goes on with the limits of the device
  only (`aClosedRegisterStopsNobody`).

Limits of this design: a factory reset (or reinstalling Windows) gives a new identifier; the counts are what the device reports.

### Reports page (owner request, 26 December 2026)

- **Any period.** Arrows go back day by day, week by week or month by month (`periodRange`), and the calendar with the monthly file
  follows. The total is compared with the same stretch of the period before (`earlierRange`).
- **One chart** (`ColumnChart`, shared Canvas): the days of the period, or the hours of a day; what was not paid is hatched, the
  profit has its own plot below. A touch, a finger drawn across or the mouse reads a column; a button turns it into a table; from a
  day it goes to the sales of that day.
- **More figures**, all from values that were already computed: profit share, average sale, average selling day, sales by hour,
  shares of customers and payment methods. Shares are bars from one base line in place of the ring.
- **Fixed on the way.** A sale at exactly midnight of the first day was left out of its period; profits of the days after a clock
  change were not found; the arrows of the calendar pointed the wrong way; credit sales were listed as payment method "other".
- No amount is calculated differently (`ReportsCalculationsTest`).

### Phone held sideways, tablets and narrow windows (owner request, 26 December 2026)

Before, a phone held sideways (800 x 360) spent its height on the page title, the bottom bar and docked buttons.

- **Navigation.** In a short window (under 480 dp high) and in windows of 600 to 900 dp, a narrow rail at the side takes the place of
  the bottom bar (`SideRail`). From 900 dp on it is the wide navigation as before.
- **Pages** (`Windows.kt`). `LocalShortWindow` says that there is width but little height: the title line is 52 dp and holds the
  search field or the tabs, lists have two columns, save buttons move into the title line, and the title line goes while the
  keyboard is open. `SummaryAndList`, `PageColumns` and `PanelColumns` put the parts of a page beside each other from 600 dp on, so
  tablets and the desktop gain as well: products beside the invoice, the stock of a unit beside its product, a customer beside
  their sales.
- **Turning the phone keeps what was typed.** The sale, product and invoice pages asked for their data again when they were built
  again, which put the saved values back over the changes. Open dialogs and the chosen tab stay too. This was wrong before.
- **Evidence.** Pictures of every page at 800 x 360, 640 x 360, 915 x 412, 800 x 1280 and 1200 x 800, checked by eye;
  `SellerNavHostTest`, `SellerAppTest.aPhoneHeldSideways...`, `WindowsTest`, and one test per form for turning.
- **Not verified:** a real phone: the open keyboard, a camera cut-out, system buttons at the side.

### Signed Windows build, large tests and hardening (owner request, 26 December 2026)

**Signing.** The program and its installer are signed when a certificate is configured, see
[windows-release.md](windows-release.md). The MSI job makes a certificate for that run only and checks both signatures. No real
certificate exists yet: buying or using one is the owner's decision, so releases stay unsigned until then.

**Tests that use the application at random**, see [random-shop.md](random-shop.md): a random shop whose books are kept a second
time by the test (desktop, Android device, Firebase emulators with a connection that breaks), random clicks on every page, Android's
`monkey` on the release build, random mouse and keyboard use of the installed Windows program, and a shop with 20,000 sales.

**Found and fixed by them** (each with a test):

- Returns: a unit on two lines counted as fully returned too early; the last 0.1 of 10 kg was refused after 9.9.
- Queue of sales: a request without an answer stopped it for ever; an old copy in the SDK or an empty value that the server drops was
  taken for a conflict; corrected boxes, counted stock and moved sales overtook the queue; one sale of a removed customer kept
  a new device empty.
- A list of 20,000 sales read the database for every row (2.0 s, now 0.06 s).
- A code made by hand in the admin application was refused by the seller application until its status was changed.
- Printing from any page of the Android application stopped it, on every version since the pages are Arabic on every phone (22 November;
  1.2.5 does not print yet). Found by the random taps on Android 7: the tests of the pages had replaced the printer by a pretended one.
- On Android 7 to 9 no exported file could be saved to the downloads: the permission was in the manifest, but nobody asked the user for
  it (1.2.5 too). It is asked now with the first file.
- The bar of paid and unpaid money stopped the application when its window had almost no width for a moment, as while a phone is turned or
  a window is pulled. Found by the random taps on Android 7; the random clicks on the computer now squeeze the window too.
- Deleting a sale whose payment method was deleted before stopped the application: the box goes with its method, and a refused deletion had
  no answer on the page. Now the page says why and nothing changes; editing says the same. Found by random clicks (seed 13). What should
  happen to the money of such a sale is the owner's decision, so the rule itself is unchanged.
- The titles of all dialogs had no style of ours and were written in the system's font.
- Settings on Windows: DataStore changes its version before its cache, so a reader opens the file while the new one is put in its place.
  Windows refuses that (an antivirus program causes the same) and DataStore passes the error on. Whoever was reading stops: a page, or
  unseen, the synchronization, and what was just written is not sent before the next start. Found because three tests failed on Windows in
  two runs: `RandomShopTest` with `FileNotFoundException`, `nothingIsLostOnAnUnreliableConnection` and `clearingTheDataDoesNotGiveNewSales`
  without ever sending. With 3 of 100 accesses refused on purpose the second fails here in the same way; with `PatientStorage`, which tries
  again for about three seconds, all pass three times in a row under the same refusals. Real Windows then showed that trying again is not
  enough: six that read all the time never let the seventh replace the file. So the program's own readers and writers now wait for each other,
  and `theProgramNeverReadsAndReplacesTheFileAtTheSameTime` behaves like Windows on every computer (210 refusals before, none now).
- The first explanation of `nothingIsLostOnAnUnreliableConnection` (commit `bcc6487`: 20 seconds are too short) was not the cause. The longer
  wait stays, because Firebase itself pauses for up to 30 (database) or 60 (Firestore) seconds after an outage.
- The device tests of Android 7 stood still once for 30 minutes on GitHub, before the first result. The reason is not known; the script now
  ends them after 15 minutes and prints where they stood.
- `MinifiedSmokeTest` still never runs (`baseline.md`): R8 removes thousands of names from the application that the test library needs.
  The lane now says so, and `device-print-and-save.py` and `device-random-taps.sh` drive the same APK from outside.
- Backups: with 256 MB of memory (a common limit on phones, measured on the JVM) a shop with more than about 3,000 operations of the
  new queue could not be backed up or restored; now about 13,000, and beyond that a message instead of a closed application.

**Numbers of this round.** Random shop: 13 seeds x 5,000 steps with the books compared after every step. Random clicks: seeds 1 to 8,
then 15 more runs with windows that shrink to nothing, 24,300 actions on three window sizes. 1,570 automatic tests (1,420 Android and shared,
124 desktop, 26 against the Firebase emulators), 0 failed.

On GitHub, commit `80e6834`: the minified Android application on Android 7 and 16, 6 rounds of 2,500 random events each, prints and saves an
invoice, and the books add up; the installed Windows program, 3 rounds of 700 random actions that showed 49 to 60 different pictures, the
books add up; 1,500 changed settings beside 25.6 million reads on Windows, none refused. Not verified: a phone in the hand, a merchant's
computer, the live server.

**Hardening.** Backups, server data, subscription requests and names with damaged or hostile content are refused or ignored
instead of failing the application. Releases are built only for version tags; the job with the signing key does not publish, the
job that publishes does not build; actions are pinned to commits and WiX to a checksum. Points about the server and the keys are
reported to the owner directly.

#### Two devices

Approved by the owner on 2026-12-27 and done: all devices of a shop can sell, correct and count at the same time, also without a
connection. How it works, what decides and the limits: "Version 2" in `docs/qa/stage11-server-contract.md`.

- Stock and boxes travel as differences. A count, a corrected box and a quantity typed in the product form go through the queue too.
- Two devices cannot give the same number to different sales. A shop with one device counts on as before; once a second device
  sells, it gets a range of its own (for example 400001). A number both gave out before they heard of each other changes once.
- If two devices change the same sale, the first one counts. The other device takes its change back, shows the sale as it is now and
  says so in the synchronization sheet, until the merchant has read it. Nothing waits behind it.
- What one device changes or deletes in a sale, a stock or a price arrives on the others, also after a long break.
- A sale no longer moves the whole shop, only its own rows and one small transaction for each box.
- What could not be sent is tried again after a minute at most while there is a connection, and at once when it returns (before:
  a pause of up to 6 hours).

Tests: `SharedShopQueueTest` (the queue), `SharedShopContractTest` (two devices), `ManyDevicesContractTest` (three devices, random,
connections that break, applications that are closed and started again); see `docs/kmp/random-shop.md`.

Each box on the server remembers the last event of each device (`_applied`), so that money whose answer was lost is not counted again.
The owner approved this field on 2026-12-27: "What a box remembers" in `docs/qa/stage11-server-contract.md`.

Results on 2026-12-27: 1,599 automatic tests (1,434 Android and shared, 124 desktop, 41 against the Firebase emulators), 0 failed. The
three devices now lose their connection at any moment, also in the middle of sending; 8 cases of 80 steps, 0 failed, among them the
one that showed the money counted twice before. Not verified: a phone and a merchant's computer on the live server.

The random taps on Android 16 then found an old crash, also in 1.2.5: the synchronization sheet stopped the application while sale 1
and cash box 1 both waited, as after the first sale of a new shop without a connection. Fixed, with a test that showed it.

**Open: the queue keeps every event for ever**, also in the backup, where it is four fifths of the size.

### K10 — Admin app (same pattern, after the seller is complete)
- [ ] K10.1 Plan the admin moves by reusing K2–K9; this task only produces the task list in `progress.md`.  
  - commit: _pending_ · evidence: _pending_
- [ ] K10.x Execute the plan one screen per task.  
  - commit: _pending_ · evidence: _pending_

### K11 — Final verification
- [ ] K11.1 Full Android regression: all JVM tests, device CI API 24–36, R8 smoke, coverage gates, lint 0 errors.  
  - commit: _pending_ · evidence: _pending_
- [ ] K11.2 Desktop: all desktop tests on Windows CI; MSI install, launch and uninstall smoke test.  
  - commit: _pending_ · evidence: _pending_
- [ ] K11.3 Cross-platform data test: the same merchant on Android and desktop. Sales from both appear on the other side, with no duplicates.  
  - commit: _pending_ · evidence: _pending_
- [ ] K11.4 Final docs and Arabic report (template in section 7).  
  - commit: _pending_ · evidence: _pending_

## Post-migration backlog

- ~~Existing behaviour, found in K4.3: after switching accounts on one device, the earlier merchant's customers, sales and debts stayed visible.~~ Fixed with one database file per merchant (owner-approved): `MerchantDatabaseSelector`; signing in as another merchant restarts the app first. No schema change, nothing is deleted. Rows already mixed before the fix cannot be separated; they stay with the signed-in merchant. Tests: `MerchantDatabaseSwitchTest`, `ActivationMerchantSwitchTest`. **Not verified:** the restart itself on a device. Settings outside the database (DataStore) are still shared between accounts. Desktop has no sign-in yet and must use `merchantDatabaseName` when it gets one (K7).

- `MerchantIsolationTest.inventorySessionsStartUnderTheNewMerchant` is timing dependent (no wait for the view model's write). Make it await the second row. (do not touch during KMP)

- **Chat key mismatch (read from code, not verified at runtime):** the seller uses `chat/{activationCode}` (`ChatViewModel.loadChat`), the admin uses `chat/{merchant.id}` (`ChatListScreen`, `ChatListViewModel`), and profile ids differ from codes. Needs the owner's test and approval before any change; it affects the Firebase data shape.

Declared but not imported anywhere in `src/main` (verified by grep on 2026-11-23). Removal needs owner approval and is **not part of the KMP work**.

- `com.google.firebase:firebase-analytics` (`:app`, `api`). **Caution:** the Analytics SDK initialises itself without any import (content provider and manifest merge), so removing it changes behaviour (events and device data collection stop). Treat it as a product decision, not a cleanup.
- `com.google.firebase:firebase-config` (`:app`, `api`): no `remoteconfig` import.
- `androidx.compose.ui:ui-graphics` (catalog entry, no module references it).
- `androidx.compose.ui:ui-tooling-preview` (catalog entry, no module references it).

## Proposed tasks (need owner approval, not started)

- [ ] **K1.0 CI hardening: Gradle dependency cache + `concurrency` cancel-in-progress for `seller-qa.yml`.** Needs owner approval; it edits a workflow.
  **Partly done (owner approved, 2026-12-23):** `restore-keys`, one downloads-only cache (`modules-2`) per lane, and longer retries. Measured with a local server that answers 429: Gradle's default gives up after 3 attempts in 3 s; with the new settings in `gradle.properties` it goes on and succeeds. The caches were restored in all ten jobs of run 51279239215. In that run API 35 still failed on a download: Robolectric fetches its Android images itself (343 MB), so they now have their own cache. `concurrency` is **not** done, it still needs approval. The text below describes the state before.
  Current state (checked): `seller-qa.yml` already caches `~/.gradle/caches` with `actions/cache@v4` in its three job types (lines 27, 82, 144), with one exact key `seller-qa-<os>-<hash of *.gradle.kts, gradle/*.gradle, libs.versions.toml>` and **no `restore-keys`**; the post-step is skipped when a job fails (seen in #90, #91, #93), so a failed job does not refresh the cache; every change to a build file starts from an empty cache and re-downloads everything from Maven Central. `gradle/actions/setup-gradle` is **not** used. There is **no `concurrency:` block** (superseded runs keep running). The release workflows use `actions/setup-java` with `cache: gradle`.
  Proposal: add `restore-keys` (prefix) so a changed key still starts warm, consider `gradle/actions/setup-gradle` (or caching `~/.gradle/wrapper` too), and add `concurrency: group: seller-qa-${{ github.ref }}` with `cancel-in-progress: true`.
  - commit: _pending_ · evidence: _pending_
