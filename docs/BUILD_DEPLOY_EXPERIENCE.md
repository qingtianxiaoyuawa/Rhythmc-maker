# Build and deployment experience

## 2026-12-05 · 2.4.116 · owo-lib removal

- Baseline: `60b2c0f467dc458f5c70e92a8f370cf306079b50` (`2.4.115`), isolated worktree `codex/about-imgui`; the main workspace had protected pre-existing edits and was not used for staging.
- Removed the obsolete owo-lib screens and their stale callers; removed the Wisp Forest repository, Gradle dependency/property, and Fabric `depends.owo` entry. Updated `README.md` and `.docs/agents/domain.md` to identify the ImGui screen entry points and WebGUI HUD boundary.
- Verification: `gradlew.bat deploy --build-cache --offline --console=plain` on JDK 25.0.1; `BUILD SUCCESSFUL` in 1m 40s; `check` and regression tasks passed. Runtime dependency report contains no owo-lib/Wisp Forest entries. Built JAR metadata has no owo dependency or owo nested jar; version `2.4.116`; size 28,603,461 bytes; SHA-256 `816BDC4BE33A1D944EB8399B5ED9039FE5C3211397B8D54F9C48DB1B079C0C58`.
- Local stale owo-lib remapped cache entries (five files under the isolated worktree's `.gradle` and `build` directories) were removed; user-level Gradle caches were left untouched. Managed source-directory paths were unchanged by the build.
- Deployment: backed up `2.4.115` (SHA-256 `72264EBBAF35FC9763EEEA94A661AEC5D67BC545C0D1792490B4080D73896E8D`) and installed `2.4.116` into the configured Rhythmc 3.0 instance mods directory; target SHA-256 matches the build artifact and only `2.4.116` remains. No `javaw` client process was running at deployment time; the latest instance log predates the current artifact, so next-launch runtime verification remains outstanding.
- Tool limitation: minecraft-modding MCP unavailable; local source, Gradle resolution, and packaged metadata were used. A historical `replace-2.4.5` marker says `done` but its old destination no longer exists; it was not modified because it is unrelated to this release.
- Git: commit and push are performed by the current release workflow; record the resulting commit identifier in the task release record after the Git step.
