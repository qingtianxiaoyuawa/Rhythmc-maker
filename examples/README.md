# Reference projects

This directory documents where to put optional upstream snapshots for comparison. Only the reference documentation is tracked. The earlier Paper reference remains in Git history. Nothing under `examples/` is part of RhythMC Maker's Gradle source sets or runtime JAR.

## RhythMC Charter V2

Place the official Fabric client chart-editor snapshot in [RhythMC-Charter-V2](RhythMC-Charter-V2/README.md) for local comparison. Keep its package name, mod metadata, licenses, build files, and upstream guidance intact. Read its own `README.md` and `AGENTS.md` before work inside that project.

The upstream project owns its internal directories. `.agent/`, `.claude/`, `.codegraph/`, `.github/`, and `.workbuddy/` hold upstream tooling/configuration; `docs/` holds upstream documentation; `gradle/` and `libs/` support its independent build; `src/` is its Fabric mod source/resources/tests; `tools/` holds upstream development tools.