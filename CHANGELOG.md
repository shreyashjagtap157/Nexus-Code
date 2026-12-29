# Changelog

## 1.0.0
- Initial complete release of **Nexus Code**.
- Multi-provider LLM adapters: OpenAI Chat Completions, OpenAI Responses API, Anthropic Messages API (with extended thinking preservation), Google Gemini API, and OpenAI-compatible gateways/local servers.
- Local workspace management via SAF (`ACTION_OPEN_DOCUMENT_TREE`), safe ZIP import, starter Kotlin project, restorable trash, encoding detection, CRLF preservation, and binary hex viewer.
- 30+ agent tools covering file ops, search, heuristic symbol search, analysis, formatting, pure-JVM JGit, sandboxed commands, planning, notes, and opt-in web fetching.
- Unified diff review screen with per-hunk accept/reject, stale-overwrite warnings, syntax validation warnings, atomic write-ahead journal, and full undo.
- Adaptive Material 3 Compose UI with Dark/Light/High Contrast/Dynamic Color themes, two-pane tablet layouts, hardware keyboard shortcuts, and offline support.
- JVM unit test suite for provider adapters, `PathGuard`, `PatchEngine`, `AgentLoop`, and `ChangeJournalService`.
