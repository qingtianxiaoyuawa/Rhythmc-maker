# Rhythmc maker

## Project structure

- Main Java sources and tests: `cn.qingtianxiaoyu.rhythmcmaker`. The Fabric mod ID and resource namespace remain `rhythmc_maker`.
- See [the directory and package index](docs/PROJECT_STRUCTURE.md) and [the upstream reference setup](examples/README.md).

## UI and runtime dependencies

All in-game menus and editor screens use the project's Dear ImGui integration; the WebGUI-powered HUD remains a separate web UI. The project does not require owo-lib. Chart workspace/import, scene editing, settings, About, and support QR screens are implemented in the native ImGui screen flow.

## Launch the test client

Use JDK 25 to run Gradle. The mod targets Java 21 for Minecraft 1.21.11.

To preview the WebGUI sidebar in a regular browser, open `src/main/resources/assets/rhythmc_maker/textures/gui/sidebar.html?preview=editor`. Other preview modes: `playback`, `paused`, and `hub`.

Run the following command after cloning the project:

```powershell
.\gradlew.bat buildAndRunClient
```

This compiles the project first, then starts Fabric Loom's development client with RhythMC Maker and its bundled Arcade runtime dependencies. The client task is intentionally separate from the normal `build` task so CI and packaging builds do not open a Minecraft window.

Fabric mod for Minecraft 1.21.11.

A useful tool to make Rhythmc3.0 chart
