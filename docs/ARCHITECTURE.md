# Architecture & UI Guide

DevForge follows an **MVVM + Repository** architecture built with **Jetpack Compose**, **Material Design 3**, **Kotlin Coroutines / Flow**, **Room**, **Cloud Firestore**, and **Hilt**.

---

## 1. Application Entry & Dependency Injection

### Application & Activity Lifecycle
- **`DevForgeApplication`** (`app/src/main/java/com/example/DevForgeApplication.kt`): Annotated with `@HiltAndroidApp` and registered in `AndroidManifest.xml` as `android:name=".DevForgeApplication"`.
- **`MainActivity`** (`app/src/main/java/com/example/MainActivity.kt`):
  - Annotated with `@AndroidEntryPoint`.
  - Injects `AppDatabase` via `@Inject lateinit var appDatabase: AppDatabase`.
  - Initializes Firebase App Check via `configureAppCheck(this, intent)` **before** calling `setContent`.
  - Enables edge-to-edge rendering (`enableEdgeToEdge()`) and mounts `DevForgeTheme { Surface { AppNavigation() } }`.

### Hilt Provider Module
- **`DatabaseModule`** (`app/src/main/java/com/example/di/DatabaseModule.kt`), installed in `SingletonComponent`:
  - `provideAppDatabase(@ApplicationContext context: Context): AppDatabase` (`@Singleton`)
  - `provideTaskDao(database: AppDatabase): TaskDao`
  - `providePackageCacheDao(database: AppDatabase): PackageCacheDao`
  - `provideFileCacheDao(database: AppDatabase): FileCacheDao`
  - `provideColumnCacheDao(database: AppDatabase): ColumnCacheDao`
  - `provideBoardInitDao(database: AppDatabase): BoardInitDao`

`AppDatabase.getInstance(context)` and `DatabaseModule.provideAppDatabase(context)` return the exact same thread-safe singleton instance (`devforge_offline_cache.db`).

---

## 2. Navigation & Adaptive Shell

Defined in `app/src/main/java/com/example/ui/DevForgeApp.kt`:

1. **Authentication Gate (`AppNavigation`)**:
   - Attempts silent Credential Manager auto-sign-in (`attemptAutoSignIn`) on launch.
   - Observes `FirebaseAuth.authStateFlow()`.
   - When `currentUser == null`, renders `AuthScreen`.
   - When authenticated, scopes `MainWorkspaceShell` with `key(user.uid)` so user-specific ViewModels, Room queries, and Firestore listeners reset cleanly across account switches.

2. **Adaptive Navigation Chrome (`MainWorkspaceShell`)**:
   - Uses `BoxWithConstraints`:
     - `maxWidth < 600.dp`: Bottom `NavigationBar`.
     - `maxWidth >= 600.dp`: Side `NavigationRail` for tablets/foldables.
   - Top-level `NavHost` routes:
     - `discover` (`ROUTE_DISCOVER`) → `DiscoverScreen`
     - `studio` (`ROUTE_STUDIO`) → `StudioScreen`
     - `board` (`ROUTE_BOARD`) → `BoardScreen`
     - `cloud` (`ROUTE_CLOUD`) → `CloudScreen`

---

## 3. ViewModel & Screen Responsibilities

| Feature | ViewModel | Screen & Widgets | Key Responsibilities |
| :--- | :--- | :--- | :--- |
| **Auth** | *(Inline state + helper)* | `AuthScreen.kt` | Google Sign-In via Credential Manager (`GetSignInWithGoogleOption`), onboarding illustration, error display |
| **Discover** | `DiscoverViewModel` | `DiscoverScreen.kt` | Maven/npm/GitHub search, AI package discovery, pinning, local SAF/cached file browsing, file handoff to Studio |
| **Studio** | `StudioViewModel` | `StudioScreen.kt`, `StudioWidgets.kt` | HTML/Kotlin editing, live WebView preview, HTML→PWA conversion, streaming AI chat (`CHAT`, `DEEP_THINK`, `CODE_AUDIT`, `DOCS`), dependency audit, system architecture doc & diagram preview, E2EE secret sealing |
| **Board** | `TaskViewModel` (Hilt `@HiltViewModel`) | `KanbanBoardScreen.kt`, `KanbanBoard.kt`, `KanbanColumn.kt`, `BoardDialogs.kt` | Dynamic Kanban columns, task CRUD, long-press drag-and-drop state (`KanbanDragState`), column create/edit/reorder/delete/reset, pending sync counter & manual sync trigger |
| **Cloud** | `CloudViewModel` | `CloudScreen.kt` | Multi-tenant workspace policies (plan tier, MFA, E2EE), immutable audit log stream, telemetry charts, sign-out |

---

## 4. Kanban Board Drag-and-Drop Mechanics

Implemented in `app/src/main/java/com/example/ui/components/KanbanBoard.kt`, `KanbanColumn.kt`, `ui/screens/KanbanBoardScreen.kt`, and `viewmodel/TaskViewModel.kt`:

- **Column Layout (`KanbanColumn`)**: Horizontal `LazyRow` (`rowState`) where each `KanbanColumn` tracks its root `Rect` via `onGloballyPositioned` and cleans up stale bounds via `DisposableEffect`.
- **Gesture State (`TaskViewModel.dragState`)**:
  - Each task card uses `Modifier.pointerInput` with `detectDragGesturesAfterLongPress`.
  - On drag start: triggers `HapticFeedbackType.LongPress`, updates `TaskViewModel.startDrag(...)` (`KanbanDragState`), and renders a lifted floating drag overlay (`graphicsLayer` translation + scale + shadow elevation) plus a live drag status banner.
  - During drag: auto-scrolls the horizontal board when the pointer approaches left/right screen edges, updates `hoveredColumnKey`, highlights the hovered `KanbanColumn`, and displays a `"Release to move to <Column>"` banner.
  - On drop: `TaskViewModel.endDrag(false)` moves the task to the hovered column via `moveTask(...)` (updating Room immediately and syncing to Firestore) or reorders vertically within the column.
- **WIP Indicators**: Columns with `wipLimit > 0` display `count/limit` badges and turn into a warning badge (`count/limit WIP!`) when exceeded.

---

## 5. UI Testing & Accessibility Identifiers

Primary interactive elements expose deterministic `Modifier.testTag(...)` values:
- Navigation items: `nav_discover`, `nav_studio`, `nav_board`, `nav_cloud`
- Authentication: `google_sign_in_button`
- Kanban board: `kanban_column_<lowercase_column_key>` (e.g., `kanban_column_in_progress`), `kanban_card_<task_id>` (e.g., `kanban_card_t1`)
