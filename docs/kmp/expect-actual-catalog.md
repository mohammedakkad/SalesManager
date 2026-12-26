# expect/actual catalog

Every platform abstraction: declaration, implementations and tests (master prompt, section 6).

| Declaration | Module | Actuals | Why | Tests |
|---|---|---|---|---|
| `AppDatabase.inTransaction` | `:shared:core-data` | `androidMain`: `withTransaction`; `desktopMain`: `useWriterConnection { immediateTransaction }` | Room's Android transaction API does not exist on desktop | `DesktopTransactionTest` (commit, rollback, nested); Android paths by the existing repository tests |
| `AppDatabase.reserveTransactionIds` | `:shared:core-data` | `androidMain`: `openHelper` SQL; `desktopMain`: prepared statements on the writer connection | raw SQL access differs; the two statements are shared | `DesktopBackupTest` (next id after restore); Android backup tests |
| `currentTimeMillis()` | `:shared:core-model` | `jvmSharedMain`: `System.currentTimeMillis()` | default timestamps of models; `java.*` is not allowed in `commonMain` | used by every model constructed in tests |
| `PdfPageSink`, `PdfCanvas`, `PdfTextMeasurer` | `:shared:core-pdf` | interfaces. `androidMain`: `AndroidPdfPageSink`, `AndroidPdfCanvas`, `AndroidPdfTextMeasurer` (`PdfDocument`, `StaticLayout`). `desktopMain`: `DesktopPdfPageSink`, `DesktopPdfCanvas`, `DesktopPdfTextMeasurer` (PDFBox, Java2D shaping) | drawing, text measurement and the file format are platform APIs | `SharedPdfDocumentsTest` (both targets); `AndroidLineRulesTest`, `DesktopPdfPageSinkTest` (desktop); `PdfLayoutRenderTest`, device PDF fixtures and `qa/pdf-verifier` (Android) |
| `randomUuidString()` | `:shared:core-model` | `jvmSharedMain`: `UUID.randomUUID().toString()` | default ids of `Employee`, `ReturnInvoice`, `ReturnItem` | used when those models are constructed in tests |
| `plainTextClipEntry` | `:shared:seller-ui` | `androidMain`: `ClipData`; `desktopMain`: AWT `StringSelection` | a clipboard entry has no common constructor | `HomeAndChatScreensTest` (desktop), chat UI tests (Android) |
| `StoreSettings` | `:shared:core-domain` | interface; `StoreSettingsImpl` in `:shared:core-data` | seller-ui must not see DataStore | `SettingsScreenTest`, settings UI tests |
| `BarcodeScanner` | `:shared:seller-ui` | optional composable slot; Android passes the camera scanner, the desktop none | there is no camera scanner on the desktop | `ProductScreensTest`, `InvoiceItemsScreenTest` |

Both actuals are shared by Android and desktop, so behaviour is the same call as before the move.
| `AppDatabase.isInTransaction` | `:shared:core-data` | `androidMain`: Room's `inTransaction()`; `desktopMain`: a coroutine context element set by `inTransaction` | Room's check is Android-only | `DesktopTransactionTest` |
| `MerchantDataGate` | `:shared:core-domain` | interface. Android: `MerchantDatabaseSelector`; `desktopMain`: `DesktopMerchantGate` | one database file per merchant; only the platform can restart the application | `DesktopMerchantGateTest`; Android switch tests |
| `ConnectivityStatus` | `:shared:core-domain` | interface. Android: `NetworkMonitor`; desktop: `DesktopConnectivity` | Java has no network callback, so the desktop looks every five seconds | used by `SellerAppTest` through a fake |
| `ComputerInput` | `:shared:seller-ui` | `LocalComputerInput`: null on Android; `KeyboardInput` feeds it on the desktop | shortcuts, Enter and USB scans exist only on a computer | `KeyboardInputTest`, `SellerAppTest` |
