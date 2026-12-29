# Nexus Code

**Nexus Code** is a native Android agentic coding assistant built with Kotlin and Jetpack Compose. It works strictly on local project files, lets you connect your own LLM providers across four wire formats, requires human review for every proposed file change, and keeps a full undoable change journal.

## Features
- **Multi-provider LLM connectivity** behind a single `LlmProviderAdapter` interface:
  - **OpenAI Chat Completions** (`POST {base}/chat/completions`) — SSE streaming, tool-call fragment merging by index, collapsible reasoning content.
  - **OpenAI Responses API** (`POST {base}/responses`) — streamed event parsing, optional `previous_response_id` or full-history replay, reasoning effort & summary.
  - **Anthropic Messages API** (`POST {base}/messages`) — `x-api-key`, `anthropic-version`, top-level `system`, extended thinking block preservation with signatures.
  - **Google Gemini API** (`generateContent` / `streamGenerateContent?alt=sse`) — `functionDeclarations`, `functionCall`, `functionResponse`.
  - **OpenAI-compatible gateways & local servers** — LiteLLM, OpenRouter, vLLM, Ollama, LM Studio, NVIDIA NIM with custom path overrides and auth schemes (`Bearer`, `x-api-key`, `api-key`, custom header, none).
- **Local Workspace & File Engine**:
  - Open folders via Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) with persisted URI permissions, or import ZIP archives safely (zip-slip protection, absolute-path blocking, size/count caps).
  - Single canonical `PathGuard` blocking traversal, null bytes, escaping symlinks, and protected paths (`.git/**`, keystores, `.env*`).
  - Lazy-loaded file tree, search, restorable trash, create/rename/move/copy/duplicate/delete, encoding detection (UTF-8, UTF-16 BOM, Latin-1), CRLF/LF preservation, paged reads, and binary hex viewer.
- **Agent Tools (30+ tools)** including file ops, search (`grep`, `find_files`, heuristic `symbol_search`), validation (`json`, `yaml`, `xml`), built-in formatting (`JSON`, `XML`, `Markdown`), local pure-JVM **JGit** operations, optional sandboxed commands, task planning, persistent workspace notes, and opt-in `fetch_url`.
- **Review, Safety & Undo**:
  - Every edit, move, delete, and commit is queued as a `ProposedChange` with syntax-highlighted unified diffs, per-hunk accept/reject, and per-file/bulk actions.
  - Stale disk overwrite warnings (SHA-256 hash check) and unparseable JSON/XML/YAML warnings.
  - Atomic writes (temp file + `fsync` + rename) recorded in a per-task change journal with single-change and whole-task undo.

## Adding Providers (Worked Examples)
1. **OpenAI (Chat or Responses)**: Tap **Providers → +**, select the *OpenAI (Chat)* or *OpenAI (Responses)* preset, enter your API key (encrypted in Android Keystore), tap **Fetch** to load models or type a model name, and tap **Test**.
2. **Anthropic**: Select *Anthropic*, enter your key (sent via `x-api-key` with `anthropic-version: 2023-06-01`), optionally set Reasoning Effort for extended thinking.
3. **Google Gemini**: Select *Google Gemini*, enter your API key (sent via `x-goog-api-key`), use `gemini-2.5-flash` or fetch available models.
4. **Local Ollama / LM Studio**: Select *Ollama* (`http://127.0.0.1:11434/v1`) or *LM Studio* (`http://127.0.0.1:1234/v1`). Leave **Allow HTTP for local hosts** enabled; auth scheme defaults to *None*.

## Android Limitations
- **Command execution**: Android sandboxes apps without root access. Only binaries actually present on the device (and explicitly enabled in **Settings → Sandboxed Commands**) can run, and they cannot access other apps' data.
- **No remote Git pushes/pulls by default**: Built-in JGit handles local repositories only (`status`, `diff`, `log`, `add`, `commit`, branches) with no force operations or history rewriting.
- **No bundled LLM**: You must configure your own API endpoint or local server.

## Permissions & Privacy
- `INTERNET` / `ACCESS_NETWORK_STATE` — only used to reach providers you configure (and allowlisted HTTPS domains if Web Tools is enabled).
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC` / `POST_NOTIFICATIONS` — displays progress and a **Stop** button while a task is actively running.
- Zero analytics, zero off-device crash reporting, zero hardcoded keys.

## Future Work / Left Out on Purpose
- Full interactive PTY terminal emulation (blocked by Android app sandbox).
- LSP-backed semantic symbol navigation & automatic multi-language formatting (symbol search is explicitly heuristic regex-based; non-JSON/XML/Markdown languages display the CLI formatter command instead of inventing formatting).
- Remote Git push/pull/fetch with SSH/credential manager UI.
