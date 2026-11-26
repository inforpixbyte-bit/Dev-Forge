# AI, Security & Integrations Guide

---

## 1. Firebase AI Logic (`AiStudioRepository`)

Implemented in `app/src/main/java/com/example/data/ai/AiStudioRepository.kt` using `Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")` with a 60-second `withTimeout` guard and no client-side API key.

### Capabilities & Structured Output Schemas

| Method | Mode / Schema | Purpose |
| :--- | :--- | :--- |
| `streamWorkspaceAssistant(prompt, mode, codeContext)` | Streaming text (`ChatMode`: `CHAT`, `DEEP_THINK`, `CODE_AUDIT`, `DOCS`) | Streams workspace guidance scoped to up to 6,000 chars of active code context |
| `discoverPackagesWithAi(query)` | JSON schema (`packages[]`: `name`, `groupOrOwner`, `ecosystem`, `latestVersion`, `license`, `description`, `downloadUrl`) | Returns 6 curated open-source packages (`MAVEN`, `NPM`, `GITHUB`) |
| `auditDependencies(configText)` | JSON schema (`summary`, `securityScore`, `findings[]`, `updatedConfigText`) | Scans dependency files for CVEs, upgrades, and license risks (`SAFE`, `UPDATE_AVAILABLE`, `VULNERABLE`) |
| `generateCodeCompletionOrRefactor(code, instruction)` | Plain text (code fences stripped) | Applies refactoring instructions to up to 14,000 chars of source code |
| `convertHtmlToPwa(htmlSource, appTitle)` | Plain HTML5 | Converts HTML input into a self-contained PWA with embedded manifest and inline service worker registration |
| `generateArchitectureAndDiagram(projectName, stack, description)` | JSON schema (`markdownDoc`, `diagramTitle`, `nodes[]`, `edges[]`) | Produces architecture markdown and a 5–7 node diagram across `CLIENT`, `EDGE`, `COMPUTE`, `DATA`, and `SECURITY` layers |

---

## 2. Authentication (`GoogleAuthHelper`)

Implemented in `app/src/main/java/com/example/firebase/GoogleAuthHelper.kt`:
- Uses **Jetpack Credential Manager** (`CredentialManager`) paired with **Firebase Auth**.
- **Silent Sign-In**: `attemptAutoSignIn` queries `GetGoogleIdOption` with `setFilterByAuthorizedAccounts(true)` and `setAutoSelectEnabled(true)` on launch.
- **Interactive Sign-In**: `GoogleSignInButton` invokes `GetSignInWithGoogleOption` with `R.string.default_web_client_id`, exchanges the returned `GoogleIdTokenCredential` ID token via `GoogleAuthProvider.getCredential`, and signs in to Firebase Auth.
- **Sign-Out**: `signOut` clears Credential Manager state (`ClearCredentialStateRequest`) inside `NonCancellable` and signs out of `Firebase.auth`.
- Anonymous and password-based sign-in are intentionally not used.

---

## 3. Firebase App Check (`AppCheckHelper`)

Implemented in `app/src/main/java/com/example/firebase/AppCheckHelper.kt` and called in `MainActivity.onCreate`:
- Ensures `FirebaseApp.initializeApp(context)` is called first.
- **Debug builds (`BuildConfig.DEBUG`)**: Reads optional `FIREBASE_APPCHECK_DEBUG_TOKEN` from the launch `Intent` extra, persists it synchronously to App Check's debug SharedPreferences store, and installs `DebugAppCheckProviderFactory`.
- **Release builds**: Looks up `@string/recaptcha_site_key` and installs `RecaptchaAppCheckProviderFactory`.

---

## 4. End-to-End Encryption & Hashing (`CryptoVault`)

Implemented in `app/src/main/java/com/example/security/CryptoVault.kt`:
- **Key Storage**: Generates and retrieves a 256-bit AES key (`devforge_workspace_e2ee_aes256`) stored inside `AndroidKeyStore`.
- **Encryption (`encrypt`)**: Uses `AES/GCM/NoPadding` with a 128-bit GCM authentication tag and random cipher-generated IV, returning the envelope format:
  ```text
  E2EE_AES256GCM:<Base64_IV>:<Base64_Ciphertext>
  ```
- **Decryption (`decrypt`)**: Validates the `E2EE_AES256GCM` prefix, extracts IV and ciphertext, and decrypts using `GCMParameterSpec`.
- **Digests (`sha256`)**: Computes lowercase hexadecimal SHA-256 hashes for cached files and AI-curated package IDs.

---

## 5. Open-Source Registry APIs (`RegistryApiService`)

Implemented in `app/src/main/java/com/example/data/remote/RegistryApiService.kt` with `OkHttpClient` (12s connect / 15s read timeout, `BASIC` HTTP logging) and `MoshiConverterFactory`:

| Client | Base URL | Endpoint |
| :--- | :--- | :--- |
| `MavenCentralApi` | `https://search.maven.org/` | `GET solrsearch/select?q=...&rows=12&wt=json` |
| `NpmRegistryApi` | `https://registry.npmjs.org/` | `GET -/v1/search?text=...&size=12` |
| `GitHubApi` | `https://api.github.com/` | `GET search/repositories?q=...&sort=stars&per_page=12` |

Search results are normalized into `PackageArtifact` and cached offline via `PackageCacheDao` (`PackageSearchRepository.kt`).
