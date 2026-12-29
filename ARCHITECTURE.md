# Architecture

Nexus Code uses clean package-level separation inside a single Gradle `:app` module so the agent loop and core engines run in pure JVM unit tests without Android dependencies:

- `com.example.core.model` — immutable domain models (`ProviderProfile`, `TaskSession`, `AgentMessage`, `ToolCallRecord`, `ProposedChange`, `JournalEntry`, `Workspace`, `AppSettings`) and JSON/redaction/sanitization utilities.
- `com.example.core.storage` — Room database (`AnvilDatabase`), Keystore-backed `SecretVault`, DataStore `AppPreferences`, canonical `PathGuard`, `AtomicFileWriter`, `ChangeJournalService`, `WorkspaceRepository`, and `SessionExporter`.
- `com.example.core.provider` — `LlmProviderAdapter` interface, `SseReader`, `RetryPolicy`, `ProviderErrorMapper`, `HttpClientFactory` (TLS + optional custom CA + cleartext local guard), and the four API adapters (`OpenAiChatCompletionsAdapter`, `OpenAiResponsesAdapter`, `AnthropicMessagesAdapter`, `GeminiGenerateContentAdapter`).
- `com.example.core.tools` — `DiffEngine`, `PatchEngine`, `FileEncodingUtils`, `SyntaxValidator`, `CodeFormatter`, `SymbolSearchEngine`, pure-JVM `JGitManager`, sandboxed `CommandRunner`, opt-in `WebFetcher`, and `WorkspaceToolRegistry`.
- `com.example.core.agent` — pure-Kotlin `AgentLoop` depending only on `AgentPersistence`, `AgentToolBridge`, `AgentInteractionGate`, and `LlmProviderAdapter`.
- `com.example.service` — `AgentForegroundService` showing live progress and a Stop action.
- `com.example.ui` — Jetpack Compose Material 3 UI (`HomeScreen`, `TaskScreen`, `FilesScreen`, `ReviewScreen`, `JournalScreen`, `GitScreen`, `ProvidersScreen`, `SettingsScreen`) and `MainViewModel`.

## Approval & Journal Flow
1. Model calls a mutating tool (`write_file`, `apply_patch`, `replace_in_file`, `create_dir`, `move_path`, `delete_path`, `git_commit`).
2. `WorkspaceToolRegistry` validates paths through `PathGuard`, checks protected patterns, validates syntax (JSON/XML/YAML), compares SHA-256 hash against the last read, and emits a `ProposedChange` with unified diff hunks.
3. Unless `AUTO_APPROVE_EDITS` is active (and the change is neither a delete, commit, stale overwrite, nor unparseable file), the loop pauses at `WAITING_APPROVAL` and the user reviews hunks in `ReviewScreen`.
4. Upon approval, `AtomicFileWriter` writes to a temp file, calls `fd.sync()`, and renames atomically. A `JournalEntry` containing the original content is persisted so any single edit or entire task can be undone (recording each undo as its own entry).

## Threat Model Summary
- **Credential leakage**: API keys and custom CA PEMs are encrypted with Android Keystore and excluded from Room, logs, Auto Backup, and session exports. Error bodies are redacted before display.
- **Path traversal & symlink escape**: Every workspace operation passes through `PathGuard.resolve()`, which normalizes Unicode (NFC), blocks absolute/null/`..` paths, and verifies canonical ancestors remain strictly inside the workspace root.
- **ZIP slip**: `WorkspaceRepository.importZip()` validates every entry path, blocks traversal/absolute entries, and caps total size (100 MB) and file count (5,000).
- **Network safety**: HTTPS is enforced by default using the system trust store (plus optional imported CA). HTTP is permitted only for local loopback/LAN hosts when explicitly toggled on. `fetch_url` is off by default, HTTPS-only, GET-only, domain-allowlisted, and blocks loopback/private/link-local IPs.
- **XML XXE**: `SyntaxValidator.validateXml()` disables doctypes and external entities/DTDs.
