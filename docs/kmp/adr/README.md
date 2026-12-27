# Architecture decision records

An ADR records one decision that is expensive to reverse: the context, the options, the choice and its consequences.
The master prompt (section 6) asks for one ADR per decision. ADRs explain *why*; [`../architecture.md`](../architecture.md) and
[`../platform-matrix.md`](../platform-matrix.md) describe the resulting state.

## Statuses

| Status | Meaning |
|---|---|
| Proposed | Written, not in force. Code must not depend on it. |
| Accepted | In force. Decisions listed under hard rule 7 (master prompt, section 2) need the owner's approval first. |
| Superseded | Replaced by a later ADR; both files link to each other. |

An index entry marked "Not started" has a reserved number and no file.

## Numbering and editing

- File name: `NNNN-short-title.md`, four digits, English. Numbers are never reused.
- 0001 to 0004 are reserved below. Later ADRs take the next free number when they are written.
- Only the status and links of an accepted ADR change. A different decision needs a new ADR.
- When a status changes, update this index and the affected row of `platform-matrix.md` in the same commit.

## Index

| ADR | Decision | Task | Status |
|---|---|---|---|
| [0001](0001-module-layout-and-plugins.md) | Module layout and plugins | K0.4 | Accepted (Windows run not verified) |
| [0002](0002-desktop-firebase-strategy.md) | Desktop Firebase strategy | K1.3 | Accepted |
| [0003](0003-charts.md) | Charts on desktop | K5.5 | Accepted |
| [0004](0004-arabic-pdf.md) | Arabic PDF on desktop | K6.1 | Accepted |
| [0005](0005-desktop-updates.md) | Updates of the Windows application | K9.4 | Accepted |

Also planned by the master prompt, with no number yet:

- Desktop crash reporting: section 3 expects a local log file and no remote service, recorded in an ADR (related task K8.5).
- Desktop update: section 6 lists an update ADR (related task K9.4).

## Template

```markdown
# ADR-NNNN: <decision>

- Status: Proposed | Accepted | Superseded by ADR-NNNN
- Date: YYYY-MM-DD
- Task: Kx.y
- Owner approval: not required | pending | given on YYYY-MM-DD

## Context
The problem and the constraints.

## Options
For each option: how it works, evidence, drawbacks.

## Decision
The choice and the main reason for it.

## Consequences
What gets easier, what gets harder, follow-up tasks.

## Evidence
Commands, test names, file paths. Mark anything unchecked as "not verified".
```
