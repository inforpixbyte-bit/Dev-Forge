# DevForge

**DevForge** (`com.aistudio.devforge.xkqtzm`) is an Android Jetpack Compose developer workspace combining open-source package discovery, AI-powered code intelligence and HTML/PWA authoring, an offline-first drag-and-drop Kanban roadmap board, and a multi-tenant cloud telemetry and audit console.

---

## Core Capabilities

1. **Discover (`ROUTE_DISCOVER`)**:
   - Searches live registries (**Maven Central**, **npm**, and **GitHub**) via Retrofit + Moshi (`RegistryApiService`) with Room offline caching (`PackageCacheDao`) and pinning.
   - AI-curated package recommendations via Firebase AI Logic (`AiStudioRepository.discoverPackagesWithAi`).
   - Workspace file management (`FileCacheDao`) with direct handoff to Studio.
2. **Studio (`ROUTE_STUDIO`)**:
   - Interactive HTML/CSS/JS and Kotlin/Gradle editors with live WebView HTML preview.
   - One-click **HTML → PWA** conversion (`AiStudioRepository.convertHtmlToPwa`).
   - Reactive AI assistant (`CHAT`, `DEEP_THINK`, `CODE_AUDIT`, `DOCS`), dependency vulnerability/version audit (`auditDependencies`), code refactoring (`generateCodeCompletionOrRefactor`), and architecture + node-edge diagram generation (`generateArchitectureAndDiagram`).
   - AES-256-GCM encrypted project secrets via `AndroidKeyStore` (`CryptoVault`).
3. **Board (`ROUTE_BOARD`)**:
   - Long-press drag-and-drop Kanban board (`KanbanBoard`) with horizontal edge auto-scrolling, haptic feedback, lifted drag overlay, WIP limit warnings, and column drop banners.
   - Fully customizable columns (`KanbanColumnConfig`: title, accent color palette, WIP limit, sort order, safe deletion with task reassignment).
   - Enriched task cards (`RoadmapTask`: tags, story points, sprint/due date label, checklist progress, priority, assignee).
   - Offline-first Room persistence (`AppDatabase` + `TaskDao` + `ColumnCacheDao` + `BoardInitDao`) synchronized with Cloud Firestore (`OfflineFirstKanbanRepository`).
4. **Cloud (`ROUTE_CLOUD`)**:
   - Multi-tenant workspace RBAC/MFA/E2EE policy management (`TenantWorkspace`).
   - Immutable compliance, CI/CD, dependency, and sync audit logs (`AuditLogEntry`).
   - Telemetry snapshots and Google Sign-In session controls (`GoogleAuthHelper` + Jetpack `CredentialManager`).

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & UI** | Kotlin (`2.4.21`), Jetpack Compose (BOM `2024.09.00`), Material 3, Navigation Compose (`2.8.9`) |
| **DI & Build** | Hilt (`2.59.2`), KSP (`2.3.5`), AGP (`9.1.1`), Gradle Version Catalog (`gradle/libs.versions.toml`) |
| **Local Persistence** | Room (`2.7.0`) — `AppDatabase`, `TaskDao`, `PackageCacheDao`, `FileCacheDao`, `ColumnCacheDao`, `BoardInitDao` |
| **Cloud & Auth** | Firebase BoM (`35.1.0`), Cloud Firestore, Firebase Auth + Jetpack Credential Manager (`1.5.0`), Firebase App Check (`Debug` / `reCAPTCHA`) |
| **AI** | Firebase AI Logic (`Firebase.ai`, `gemini-3.8-flash`) with structured JSON schemas and streaming |
| **Networking** | Retrofit (`2.12.0`), OkHttp (`4.10.0`), Moshi (`1.15.2`) |
| **Testing** | JUnit 4 (`4.13.2`), Robolectric (`4.16.1`), Compose UI Test, Coroutines Test (`1.10.2`), Firebase Rules Node test (`firestore.test.js`) |

---

## Repository Layout

```text
.
├── README.md                          # Project overview and quickstart
├── docs/
│   ├── ARCHITECTURE.md                # MVVM, Hilt DI, navigation, adaptive UI, ViewModels
│   ├── DATA_AND_PERSISTENCE.md        # Room DB schema, DAOs, offline-first sync, Firestore rules
│   ├── AI_AND_SECURITY.md             # Firebase AI Logic, App Check, Credential Manager, CryptoVault, APIs
│   └── DEVELOPMENT_AND_TESTING.md     # Build setup, Gradle commands, Robolectric & Firestore rules tests
├── app/
│   ├── build.gradle.kts               # App module build, Hilt/KSP/Secrets config
│   ├── src/main/
│   │   ├── AndroidManifest.xml        # Registers .DevForgeApplication and .MainActivity
│   │   └── java/com/example/
│   │       ├── DevForgeApplication.kt # @HiltAndroidApp entry point
│   │       ├── MainActivity.kt        # @AndroidEntryPoint, App Check init, edge-to-edge host
│   │       ├── data/                  # ai/, board/, cloud/, local/, remote/
│   │       ├── di/                    # DatabaseModule.kt (Hilt @Singleton providers)
│   │       ├── firebase/              # AppCheckHelper, GoogleAuthHelper, FirestoreErrorHandler
│   │       ├── model/                 # Models.kt (domain models, enums, defaults, UiState)
│   │       ├── security/              # CryptoVault.kt (AndroidKeyStore AES-256-GCM + SHA-256)
│   │       ├── ui/                    # DevForgeApp.kt, components/ (KanbanBoard, KanbanColumn, BoardDialogs), screens/ (KanbanBoardScreen, ...), theme/
│   │       └── viewmodel/             # DiscoverViewModel, StudioViewModel, TaskViewModel, BoardViewModel, CloudViewModel
│   └── src/test/java/com/example/     # Unit, Robolectric, Compose UI, and Room DAO tests
├── firebase-blueprint.json            # Canonical Firestore entity & collection schema
├── firestore.rules                    # Zero-trust per-user Firestore security rules
├── firestore.test.js                  # Node test suite for Firestore security rules
├── gradle/libs.versions.toml          # Centralized dependency version catalog
└── metadata.json                      # AI Studio project identity
```

---

## Quickstart

### Prerequisites
- JDK 17+ (compiling Java 11 bytecode target)
- Android SDK 36 (`minSdk = 24`, `targetSdk = 36`)
- `google-services.json` provisioned in `app/` for Firebase Auth, Firestore, App Check, and AI Logic.
- No manual Gemini API key is required; Firebase AI Logic authenticates through Firebase + App Check (`.env.example` documents secret configuration).

### Build & Verify

```bash
# Build debug APK
gradle :app:assembleDebug

# Run unit, Room DAO, Compose Kanban, and Robolectric tests
gradle :app:testDebugUnitTest

# Run Firestore Security Rules tests (requires Firestore emulator on 127.0.0.1:8085)
node --test firestore.test.js
```

---

## Documentation Index

- **[Architecture & UI Guide](docs/ARCHITECTURE.md)** — MVVM structure, Hilt `DatabaseModule`, adaptive `NavigationBar`/`NavigationRail`, ViewModels, and Kanban gesture mechanics.
- **[Data & Persistence Guide](docs/DATA_AND_PERSISTENCE.md)** — Room v3 entities/DAOs (`AppDatabase`, `TaskDao`), offline-first sync & starter seeding, and Firestore collections & rules.
- **[AI, Security & Integrations Guide](docs/AI_AND_SECURITY.md)** — `AiStudioRepository` (`gemini-3.8-flash`), `AppCheckHelper`, Credential Manager Google Sign-In, `CryptoVault`, and Retrofit registry clients.
- **[Development & Testing Guide](docs/DEVELOPMENT_AND_TESTING.md)** — Gradle/Hilt/KSP configuration, test suites, emulator rules testing, and build troubleshooting.
