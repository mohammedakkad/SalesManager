# Architecture (task K0.5)

The target comes from section 3 of the [master prompt](KMP-MASTER-PROMPT.md). Module and plugin decisions, including any change to
this layout, belong to [ADR-0001](adr/0001-module-layout-and-plugins.md). Statements about today's code were checked by grep on commit `264b942`.

## Today and target

**Today** `settings.gradle.kts` includes three modules, all Android-only. `:salesmanager` and `:admin` depend on `:app`.

| Module | Role | Files in `src/main` |
|---|---|---:|
| `:app` | Android library, package `com.trader.core`: domain, Room, DataStore, Firebase | 116 |
| `:salesmanager` | Seller Android application | 132 |
| `:admin` | Admin Android application | 29 |

Since K1.2 there is also `:shared:core-model`: the KMP module exists with its source sets and two wiring tests, but holds no production code yet.

Since K1.4 there is also `:desktopApp`, an empty window with no dependency on other modules yet.

**Target** (apart from these two, only `:salesmanager` and `:admin` exist, in their current form):

| Module | Type | Contents | First task |
|---|---|---|---|
| `:shared:core-model` | KMP | Domain models and value types | K1.2 |
| `:shared:core-domain` | KMP | Repository interfaces, use cases, `MerchantContext`, pure parts of `AppNumberFormat` | K2.4, K2.5 |
| `:shared:core-data` | KMP | Room entities, DAOs, repository implementations, DataStore, backup crypto | K3.1 |
| `:shared:core-remote` | KMP | Remote interfaces; Firebase on Android and, per ADR-0002, `firebase-java-sdk` on desktop | K4.1 |
| `:shared:core-pdf` | KMP | PDF layout engine and `PdfPageSink`; desktop sink with PDFBox (ADR-0004, K6.3) | K6.2 |
| `:shared:seller-ui` | KMP | Compose Multiplatform screens, view models, navigation, theme, resources | K5.1 |
| `:salesmanager` | Android application, thin | `Application`, `MainActivity`, FCM, WorkManager, CameraX, Android DI | shrinks from K2 on |
| `:desktopApp` | JVM application, thin | `main()`, window, tray, desktop DI, scheduler, packaging | K1.4 |
| `:admin` | Android application | Unchanged until K10, then the same pattern | K10.1 |

## Target module dependencies

The master prompt lists the modules but not the edges. These edges are **proposed here**, from the module contents and today's imports.

```mermaid
graph TD
    salesmanager[":salesmanager (Android)"] --> ui[":shared:seller-ui"]
    desktop[":desktopApp (Windows)"] --> ui
    salesmanager --> data[":shared:core-data"]
    desktop --> data
    salesmanager --> remote[":shared:core-remote"]
    desktop --> remote
    ui --> pdf[":shared:core-pdf"]
    ui --> domain[":shared:core-domain"]
    pdf --> domain
    data --> domain
    remote --> data
    remote --> domain
    domain --> model[":shared:core-model"]
```

- Arrows point from the dependent module to its dependency. Cycles are not allowed.
- Changed in K4.2 (the first proposal had the opposite edge): `core-remote` depends on `core-data`, because the outbox
  transport reads `SaleOutboxEntity` and the sale payload. `core-data` must therefore never depend on `core-remote`:
  repositories that move there take `ActivationRemote`, `SyncRemote`, `ProductRemote` or `OutboxTransport`, not the Firebase classes.
- `:shared:seller-ui` does not depend on `core-data` or `core-remote`. App modules bind implementations to interfaces with Koin.
- `:admin` is not drawn: its target is planned in K10.1. Until then it still needs `:app`.

## Source sets

```mermaid
graph TD
    commonMain --> jvmShared
    jvmShared --> androidMain
    jvmShared --> desktopMain
```

Here arrows show visibility: code in `commonMain` is visible to `jvmShared`, and both are visible to the two platform source sets.
`jvmShared` works because Android and desktop are both JVM targets, so shared JVM code needs no `expect`/`actual`.

| Source set | May use | Must not use |
|---|---|---|
| `commonMain` | Kotlin standard library, KMP libraries (coroutines, Room KMP, DataStore, Koin core, Compose Multiplatform in UI code) | `android.*`, `java.*`, `javax.*`, Firebase Android SDK types, Gson |
| `jvmShared` | Everything above, plus `java.*`, `javax.crypto`, BouncyCastle, OkHttp, Gson | `android.*`, Firebase Android SDK, desktop-only APIs (AWT, Swing) |
| `androidMain` | Everything above, plus `android.*`, Firebase Android SDK | Desktop-only libraries |
| `desktopMain` | Everything in `jvmShared`, plus desktop JVM APIs and libraries | `android.*`, Firebase Android SDK |

The `commonMain` row is hard rule 4. The compiler does not enforce it when all targets are JVM targets (ADR-0001), so the Gradle task `checkCommonMainPurity`
(`gradle/kmp-common-purity.gradle`) runs before every compilation of a shared module. It is a text check, so review still matters.

Other rules:

1. Put code in the most common source set that can compile it.
2. For platform behaviour, prefer an interface with an implementation injected by Koin. Record each abstraction in `expect-actual-catalog.md` (planned, does not exist yet).
3. App modules hold entry points and platform services, not business rules.
4. Firebase types stop at the mapping layer in `core-remote`. The stored and remote data shape does not change (hard rule 7).
5. Merchant-scoped code reads the merchant through `MerchantContext` on both targets.
6. Keep existing package names when moving files, unless ADR-0001 says otherwise (K2.1).

## Where existing code goes

The [coupling inventory](coupling-inventory.md) has a target for each file. `core/` below means `app/src/main/java/com/trader/core/`,
and `sm/` means `salesmanager/src/main/java/com/trader/salesmanager/`.

| Existing code | Target | Tasks |
|---|---|---|
| `core/domain/model` | `core-model` | K2.1 to K2.3 |
| `core/domain/repository`, `core/domain/usecase`, `core/util/format/AppNumberFormat.kt` | `core-domain` | K2.4, K2.5 |
| `core/data/local`, Room and DataStore repositories in `core/data/repository` | `core-data` | K3.1 to K3.5 |
| `core/data/remote`, Firebase code in `core/data/repository` | `core-remote` (`jvmShared`, ADR-0002) | K4.1, K4.2 |
| `sm/sales` (sale commands and outbox) | `core-data`; Firebase transport behind an interface | K3.5, K4.3 |
| `sm/ui/settings/backup/BackupCrypto.kt` | `jvmShared` | K3.6 |
| `sm/util/pdf` | `core-pdf` | K6.2 |
| `sm/ui` | `seller-ui` | K5, K7 |
| `SalesManagerApp`, `MainActivity`, FCM service, workers, camera scanner, updater | stay in `:salesmanager` | - |
| `core/util`, `core/sync`, `core/device`, `core/worker` | mixed, see the per-file inventory | K2.4, K3.5, K4.5 |
| `admin/src/main` | stays in `:admin` | K10 |

`sellerDataModule` in `core-remote` wires the repositories, sale commands and synchronization for Android and the desktop; each
application adds its database, settings file, connectivity and `MerchantDataGate`.

`:app` is emptied step by step. The master prompt does not say when it is removed; that decision is open.

### Conflicts to resolve during the moves

These were found while checking the target against the code.

| Finding | Effect | Resolve in |
|---|---|---|
| `Product.kt` (`core-model`) imports `AppNumberFormat` (`core-domain`) | Creates a module cycle if both move as planned | K2.2, K2.4 |
| `AppNumberFormat` imports Compose `mutableStateOf` and `java.text` / `java.util` | Not pure Kotlin, although the inventory says "move as-is" | K2.4 |
| `Employee.kt` and `ReturnModels.kt` import `java.util.UUID`; `GetDashboardAnalyticsUseCase.kt` imports `java.util.Calendar`; several models call `System.currentTimeMillis()` | Cannot enter `commonMain` unchanged (rule 4), although the inventory says "move as-is" | K2.2, K2.5 |
| `SyncStatusObserver` imports DAOs, but the inventory places `core/sync` in `core-remote` | Creates a cycle with `core-data`; `core-data` fits better | K3.5, K4.1 |
| The inventory places Firebase repositories in `core-data`; K4.2 moves Firebase implementations to `core-remote` | This page follows K4.2 | K4.2 |
| Resolved in K6.2: `PdfPageSink` handed out an Android canvas | `PdfCanvas` and `PdfTextMeasurer` in `:shared:core-pdf` commonMain replace it; Android keeps `StaticLayout` behind them | K6.2 |
| `sm/util/export` imports UI types from `ui/reports` and `ui/theme`, but the inventory places it in `core-data` | Must be split; its UI parts belong in `seller-ui` | K7 |
| 14 files in `sm/ui` import `com.trader.core.data` directly | Breaks the rule that `seller-ui` does not depend on `core-data` | K5.1, K7 |

## Tests

| Test source set | Tests | Runs on |
|---|---|---|
| `commonTest` | Pure Kotlin tests for `commonMain` | Both targets |
| `jvmShared` test set | Tests that need JVM libraries, such as Room with the bundled SQLite driver (K3.2) and backup crypto (K3.6) | Both targets |
| Android host tests | Robolectric and Android-specific unit tests | JVM, Android target |
| `desktopTest` | Desktop implementations and screen smoke tests (K7) | JVM, desktop target |
| Android device tests | Instrumented tests and the R8 smoke lane | Emulator or device |

The Gradle names are `jvmSharedMain`, `jvmSharedTest` and `androidHostTest` (ADR-0001).

Today there are 39 Kotlin files in `app/src/test`, 136 in `salesmanager/src/test`, 4 in `admin/src/test` and 8 in `salesmanager/src/androidTest`.
Of the unit-test files, 32, 109 and 4 mention Robolectric or `androidx.test`, so most start as Android host tests. They move only when their
subject moves and they no longer need Android. The total test count may only go up (hard rule 3).

`testing/recomposition` holds helpers shared by the app modules' tests, and `qa/pdf-verifier` is a separate Gradle build; neither is an included module.
