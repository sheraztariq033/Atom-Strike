# AGENTS.md

Guidelines and verification commands for contributors and coding agents working in **Atom Strike**.

## Kotlin Formatting & Style Enforcement

This repository enforces official Kotlin code style (`ktlint_official` via `.editorconfig` and `gradle.properties`) using **Spotless** (`com.diffplug.spotless`) with `ktlint` across all `.kt` files under `app/src/` and all `.kts` Gradle scripts.

### Local Verification Commands

- **Check formatting (strict mode, matches CI):**
  ```bash
  ./gradlew spotlessCheck
  ```
- **Check formatting with CI flags (exact CI command):**
  ```bash
  ./gradlew spotlessCheck --stacktrace --no-daemon
  ```
- **Auto-format all Kotlin and Gradle Kotlin DSL files:**
  ```bash
  ./gradlew spotlessApply
  ```
- **Install Git pre-commit hooks (sets `core.hooksPath` to `.githooks`):**
  ```bash
  ./gradlew installGitHooks
  ```

## Git Hooks

A versioned pre-commit hook lives at `.githooks/pre-commit`. Once installed via `./gradlew installGitHooks`, every `git commit` automatically runs `./gradlew spotlessCheck` in strict mode and aborts the commit if any formatting violations exist.

## Project Guardrails

- Do **not** modify `signingConfigs` or `signingConfig` assignments in `app/build.gradle.kts`.
- Keep `org.gradle.caching=true` and `org.gradle.configuration-cache=true` in `gradle.properties` working with Gradle 9.3.1.
- Keep `repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)` in `settings.gradle.kts`.
- Always run `./gradlew spotlessApply` and `./gradlew spotlessCheck --stacktrace --no-daemon` before opening a pull request.
