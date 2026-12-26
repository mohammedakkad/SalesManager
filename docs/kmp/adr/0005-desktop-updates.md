# ADR-0005: Updates of the Windows application

Status: accepted (the approach is set by the master prompt, K9.4)

## Context
Both applications are released in one GitHub repository. The Android application reads `releases/latest` and needs its APK there; installed versions
cannot be changed any more.

## Options
1. **Notify and open the download page.** No code runs that the application downloaded. The user installs by hand.
2. **Download and start the MSI.** Fewer steps, but without a signature nothing proves that the file is genuine.
3. **A separate repository or server for Windows.** Keeps the feeds apart, at the cost of a second place to look after.

## Decision
Option 1. `DesktopUpdates` reads the list of releases, takes the highest `desktop-v<three numbers>` that is neither a draft nor a preliminary version,
and accepts only pages of this repository. It checks at the start and daily, tells about each version once, and the settings page has a manual check.
Windows releases are never marked as the latest.

## Consequences
- The list holds the newest 100 releases. A Windows version older than the 100 latest releases would no longer be seen.
- Option 2 can be reconsidered once the installer is signed.

## Evidence
`DesktopUpdatesTest` (order, Android tags, drafts, foreign pages, no network, told once), `SellerAppTest` (settings page).
**Not verified:** against a real `desktop-v*` release, because none exists yet.
