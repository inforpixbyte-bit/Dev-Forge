# Development & Testing Guide

---

## 1. Build Configuration

Key toolchain versions in `gradle/libs.versions.toml`:
- **Android Gradle Plugin (AGP)**: `9.1.1`
- **Kotlin**: `2.4.21`
- **KSP**: `2.3.5`
- **Hilt**: `2.59.2` (with `ksp(libs.hilt.compiler)`)
- **Room**: `2.7.0` (with `ksp(libs.androidx.room.compiler)`)
- **Firebase BoM**: `35.1.0`
- **Secrets Gradle Plugin**: `2.0.1` (configured with `.env` and `.env.example`, ignoring `FIREBASE_APPCHECK_DEBUG_TOKEN`)

### Important Gradle Note (Hilt + Kotlin 2.4.21)
`app/build.gradle.kts` includes:
```kotlin
configurations.all {
  resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
}
```
This ensures Hilt's Java annotation processor (`hiltJavaCompileDebug`) uses `kotlin-metadata-jvm:2.4.21` rather than its older transitive `2.3.0` dependency, preventing `Provided Metadata instance has version 2.4.0, while maximum supported version is 2.3.0` errors.

### Signing & Secrets Constraints
- Do not edit or delete `signingConfigs` (`release`, `debugConfig`) in `app/build.gradle.kts` or `debug.keystore` / `debug.keystore.base64`.
- Do not create a `local.properties` file in this cloud build environment (`ANDROID_SDK_ROOT` is provided by the environment).
- Use `gradle` directly rather than `./gradlew`.

---

## 2. Build & Lint Commands

```bash
# Assemble debug APK
gradle :app:assembleDebug

# Run unit & Robolectric tests
gradle :app:testDebugUnitTest

# Run Android Lint (optional, slower)
gradle :app:lintDebug
```

---

## 3. Unit, Room & Compose Robolectric Test Suites

All JVM tests run under `app/src/test/java/com/example/` with `isIncludeAndroidResources = true` and Robolectric `@Config(sdk = [36])`:

| Test File | Coverage |
| :--- | :--- |
| `ExampleUnitTest.kt` | Baseline JVM unit assertion |
| `ExampleRobolectricTest.kt` | Verifies Android resources (`R.string.app_name == "DevForge"`) |
| `TaskRoomDaoTest.kt` | Verifies `AppDatabase.getInstance` and `DatabaseModule.provideAppDatabase` / `provideTaskDao` singleton identity, plus full `TaskDao` CRUD lifecycle (`insert`, `observeAllTasks`, `observeByColumn`, `update`, `delete`) using an in-memory `AppDatabase` |
| `KanbanBoardTest.kt` | Compose UI test for cross-column long-press drag-and-drop & WIP warning badges on `KanbanBoard`, plus `OfflineFirstKanbanRepository` integration test (starter seeding, custom columns, enriched task fields, deferred pending sync queue, column deletion with task reassignment) |

---

## 4. Firestore Security Rules Testing

`firestore.test.js` uses `@firebase/rules-unit-testing` and Node's built-in test runner (`node --test`) to verify zero-trust isolation, column creation/validation, immutable fields (`userId`, `createdAt`, `columnKey`), immutable audit logs, and custom-column task moves.

To execute against a local Firestore emulator:

```bash
# Start Firestore emulator (if not already running on port 8085)
firebase emulators:start --only firestore --project devforge-test

# Run the security rules test suite
node --test firestore.test.js
```

To deploy updated rules to the provisioned Firebase project:
- Validate `firestore.rules` syntax and deploy through the Firebase integration workflow.
