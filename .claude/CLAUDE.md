# remote.net
Creates an android application interface for operating WiFi connected TV with a second 
Stack: Kotlin 2.5, Gradle 9.9 with AGP 9.5, Jetpack Compose, JUnit 4, Android lint

## Rules
- Ask before adding a dependency. Say why the stdlib won't do.
- One logical change per commit. Keep refactors separate from behaviour changes.
- New behaviour ships with tests, including the failure path.
- Lint and tests pass before a task is done. Don't suppress rules or skip tests.
- Comment why, not what.
- Ask before making structural decisions (layout, storage, public interfaces).
- After changing code, end with a review guide for an experienced programmer who doesn't know Kotlin:
  - Behavior: what changed, as before -> after, and why.
  - Where to look: the key changes as file:line, most important first. List mechanical changes (renames, imports, formatting) separately in one line.
  - Kotlin: for any construct whose behavior isn't obvious from reading it, explain what it does here and how it can go wrong, with a Java equivalent if one exists.
  - Risks: assumptions made, edge cases not handled, and any changes to public APIs, nullability, concurrency, or error handling.
  - Verification: the exact tests/commands run and their results. Say explicitly what was not tested.
- If the work is incomplete or failing, say so first.
- Scale to the change: a one-line fix gets a few lines, not every section.
- Skip this if no code changed.
- Don't commit any changes after completion of task.
- Any UI changes require updating corresponding screenshots in README.md

## Keep current
- When build, test, or lint commands are added or changed, update the Commands section here.
- Setup steps live in `docs/setup.md`. Update it in the same commit as the change.

## Commands
Run from the repository root.
- Build, lint and test: `./gradlew assembleDebug lint test`
- Fire TV module tests only: `./gradlew :firetv:test`
- Remote module tests only (SSDP search, volume): `./gradlew :remote:test`
- Find Fire TVs: `./gradlew -q :firetv:discover [--args="--timeout MS --verbose"]`
- Never run `./gradlew installDebug` without checking `adb devices`: the Fire TV may be connected.
