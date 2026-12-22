# ADR-0001: Module layout and Gradle plugins

- Status: Accepted (one condition open: the Windows run below is **not verified**)
- Date: 2026-12-22
- Task: K0.4
- Owner approval: not required (not a hard-rule-7 decision)

## Context

The migration needs KMP library modules for Android + desktop JVM, a desktop application, and unchanged Android applications,
on Gradle 9.9.2, AGP 9.5.2, Kotlin 2.4.21, compileSdk 36 and minSdk 24 (hard rule 8: stay compatible with compileSdk 36 and AGP 9.5).
A throwaway spike (local branch `spike/k0.4-desktop`, not pushed, not merged) tested the combination.

## Decision

1. **Layout:** the section 3 layout of the master prompt is kept: `:shared:*` KMP libraries, thin `:salesmanager`, `:admin` and `:desktopApp`.
   Module contents and edges are in [architecture.md](../architecture.md).
2. **Plugins:**

   | Module type | Plugins |
   |---|---|
   | `:shared:*` | `org.jetbrains.kotlin.multiplatform` + `com.android.kotlin.multiplatform.library` |
   | `:shared:*` with UI | the two above + `org.jetbrains.kotlin.plugin.compose` + `org.jetbrains.compose` |
   | `:desktopApp` | `org.jetbrains.kotlin.jvm` + `org.jetbrains.kotlin.plugin.compose` + `org.jetbrains.compose` |
   | `:salesmanager`, `:admin` | unchanged: `com.android.application` with AGP built-in Kotlin, **no KMP plugin** |

3. **Versions:**

   | Component | Version | Reason |
   |---|---|---|
   | Kotlin / Compose compiler | 2.4.21 | already pinned |
   | AGP and its KMP library plugin | 9.5.2 | already pinned |
   | Compose Multiplatform | **1.11.1** | newest line usable with compileSdk 36, see below |
   | Compose Multiplatform material3 | 1.9.0 | latest stable; versioned separately |
   | `org.jetbrains.androidx.navigation` | 2.9.2 | matches AndroidX Navigation 2.9.8 line |
   | `org.jetbrains.androidx.lifecycle` | 2.10.0 | matches AndroidX Lifecycle 2.10.0 |
   | `androidx.sqlite:sqlite-bundled` | 2.6.2 | the `androidx.sqlite` version Room 2.8.5 requires |

   Compose Multiplatform 1.12.x and 1.13.0 are **rejected for now**: on Android 1.12.2 pulls AndroidX Compose 1.12.1, whose AAR metadata
   says `minCompileSdk=37`. This corrects the "latest stable 1.12.2" candidate rows of `dependency-matrix.md`.
   Moving past 1.11.x needs compileSdk 37 first.
4. **Source sets:** `commonMain` → `jvmSharedMain` → {`androidMain`, `desktopMain`}, declared with the default hierarchy template:

   ```kotlin
   applyDefaultHierarchyTemplate {
       common { group("jvmShared") { withCompilations { it.target.name == "android" }; withJvm() } }
   }
   ```

   Directories are `src/jvmSharedMain` and `src/jvmSharedTest` (a `src/jvmShared` directory is silently ignored). The template also gives
   `commonTest` → `jvmSharedTest` → {`androidHostTest`, `desktopTest`}, so tests in the first two run on both targets.
5. **Rule 4 needs its own check.** The compiler does not enforce it: with only JVM targets, `java.util.UUID` in `commonMain`
   compiled without error and `compileCommonMainKotlinMetadata` was `SKIPPED`. K1.2 adds a Gradle check for it.
6. **Packages** keep their old names when files move (K2.1).

## Rejected alternatives

- KMP plugin in the same module as `com.android.application` or `com.android.library`: AGP 9 refuses it. Applying it to `:admin` failed with
  "The 'com.android.library' (or 'com.android.application') plugin is not compatible with the 'org.jetbrains.kotlin.multiplatform' plugin since AGP 9.0".
  The escape hatch (`android.builtInKotlin=false`, `android.newDsl=false`) is described there as temporary.
- `expect`/`actual` for code that only needs `java.*`: `jvmShared` covers it.

## Consequences

- `:app` stays an Android library and loses code to `:shared:*` step by step; it is never converted in place.
- The Android KMP library plugin has a single variant: no debug/release source sets, and unit tests are `androidHostTest`
  (`testAndroidHostTest`), so `testDebugUnitTest` does not cover shared modules. Test counting and coverage must include the new tasks.
- Adding Compose Multiplatform to the seller app did not change any existing library version (evidence below).
- Compose Multiplatform follows AndroidX Compose: a BOM upgrade and a Compose Multiplatform upgrade must be planned together.

## Evidence (Linux container, JDK 21, 2026-12-22)

| Check | Result |
|---|---|
| `:shared:spike-ui:desktopTest`, `:shared:spike-ui:testAndroidHostTest` | pass; a `commonTest` calling a `jvmSharedMain` actual ran on both targets |
| `:shared:spike-ui:checkAndroidMainAarMetadata` | pass with compileSdk 36, including navigation 2.9.2, lifecycle 2.10.0, sqlite-bundled 2.6.2 |
| Bundled SQLite opened `:memory:` in `desktopTest` | pass (Linux native library) |
| `:salesmanager:assembleDebug` depending on the spike UI library | BUILD SUCCESSFUL |
| `:salesmanager` `releaseRuntimeClasspath` before and after | 322 entries, none changed version; only `org.jetbrains.*` and `sqlite-bundled` artifacts added |
| `:desktopApp:run` under Xvfb (software rendering) and an off-screen render | Arabic letters joined, RTL layout, IBM Plex Sans Arabic regular and bold, mixed Arabic/Latin/digits line in the right order (checked by eye on screenshots) |
| Windows dependencies (`compose.desktop.windows_x64`) | resolve: `skiko-awt-runtime-windows-x64-0.144.6.jar` |

## Not verified

- **A visible window on Windows 10/11.** The Windows CI job (K1.5, `windows-latest`) compiles the desktop app and passes its off-screen render and RTL test. The window itself, the installer and Arabic shaping on Windows have not been looked at by a person.
- JDK 17 (used by CI) for the desktop application; the spike used JDK 21.
- R8 release build with Compose Multiplatform in the seller app; Room KSP on several targets (K3.1).
