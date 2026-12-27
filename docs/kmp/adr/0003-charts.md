# ADR-0003: Charts on Android and desktop

- Status: **Accepted**: option A, the shared Canvas chart
- Date: 2026-12-23
- Task: K5.5
- Owner approval: given on 2026-12-23

## Context

One chart uses a library: the seven-day sales line in `AnalyticsDashboard.kt`, with Vico 1.15.0, which is Android-only.
The charts of `ReportsScreen.kt` are already drawn by our own code with Compose `Canvas`, which is multiplatform.

`dependency-matrix.md` said that Vico 3.x needs compileSdk 37. That is true for 3.3.1 only: 3.2.3 declares
`minCompileSdk=36` and Compose Multiplatform 1.11.0, so it fits the project today.

## Options, both built in throwaway worktrees on `77a4c85` (not merged)

| | A. Shared Canvas chart | B. Vico 3.2.3 |
|---|---|---|
| `DashboardChartNativeUiTest` (unchanged) | 5/5 | 5/5 |
| Drawn on desktop (Linux, right to left) | yes | yes |
| Release APK (today 27,619,391 B) | 27,570,159 B | 27,635,695 B |
| Our code | about 120 lines, drawing included | about 70 lines, configuration only |
| Library | none; Vico is removed | new API; the 1.15 code is rewritten anyway |
| Upgrades | with Compose only | stays on 3.2.x while compileSdk is 36; 3.3+ needs 37 |
| Touch markers, zoom, scroll | we would have to write them | available |

Not verified: drawing on Windows, frame times on a device, behaviour under the R8 build at run time.

Both show whole axis steps and complete first and last day names. The current chart cuts those names and shows steps
such as 963 thousand.

## Decision

Option A. The app needs one static line without markers, zoom or scroll, the reports already use the same technique,
and it leaves one dependency less to keep in step with Compose and compileSdk. Reconsider B if interactive charts are
planned.

## Result

`SalesTrendChart` in `:shared:seller-ui` commonMain draws the chart on both platforms and Vico is removed. Beyond the
spike it also handles days with a negative total (the axis extends below zero) and never shows two equal axis labels.
