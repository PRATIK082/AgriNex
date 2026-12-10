# Agent orchestration

This feature is built by parallel agents with disjoint write scopes. The contract
package is frozen first; agents may read anything but only write inside their scope.

## Waves

| Wave | Agents | Write scope | Depends on |
|---|---|---|---|
| 0 | Architect (this session) | `specs/`, `protocol/`, `.specify/` | — |
| 1 | Firmware (F), Analysis (A), Docs (D) | `hardware/firmware/…`, `intelligence/soil-spectroscopy`, `docs/v0.3` | Wave 0 contracts |
| 2 | Mobile (M) | `platform/mobile/android/apps/soil-analyzer` | Wave 1 API stable, vectors |
| 3 | Integration (D) | `.github/workflows`, `tools/`, root docs | Waves 1–2 |
| 4 | Reviewer (this session) | fixes only in reviewed scope | all |

## Shared rules for every agent

1. Read `.specify/memory/constitution.md`, `spec.md`, `plan.md`, `data-model.md`,
   `contracts/`, `protocol/README.md` before coding.
2. Never edit files outside the assigned scope; if a contract change is needed,
   stop and report it instead of forking the schema.
3. Never invent measured values; unknown → `null` + reason. No fertilizer or
   pesticide dosing logic.
4. Keep raw data immutable; derived data must reference its source IDs.
5. Tests are part of the task, not a follow-up. If a toolchain is missing,
   state exactly what could not be run.
6. Conventional commits only if asked; the orchestrator commits, not subagents.

## Review gates

- G1: protocol tests + schema validation
- G2: firmware host tests
- G3: analysis tests + manifest schema check
- G4: Android unit tests (or documented SDK absence)
- G5: E2E simulator → app-model fixtures → report fixture

## Conflict avoidance

- `README.md`, `ROADMAP.md`, `CHANGELOG.md` are owned by D only.
- `protocol/` is frozen; changes require orchestrator approval.
- Shared Kotlin models are generated/kept in `core/protocol` inside the app and
  mirror the schemas; firmware JSON writer uses the same field names.
