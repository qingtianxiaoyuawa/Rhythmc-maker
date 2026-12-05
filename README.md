# Rhythmc maker

## Project structure

- Main Java sources and tests: `cn.qingtianxiaoyu.rhythmcmaker`. The Fabric mod ID and resource namespace remain `rhythmc_maker`.
- See [the directory and package index](docs/PROJECT_STRUCTURE.md) and [the upstream reference setup](examples/README.md).

## UI and runtime dependencies

All in-game menus and editor screens use the project's Dear ImGui integration; the WebGUI-powered HUD remains a separate web UI. The project does not require owo-lib. Chart workspace/import, scene editing, settings, About, and support QR screens are implemented in the native ImGui screen flow.

## RhythMC Net account (not yet available)

RhythMC Net is not available in this release. The title-screen account card and **关于 → 账户** remain visible in offline mode; the login button is disabled and does not open the browser. The following describes the preserved integration for a future release.

Open the account card on the right of Minecraft's title screen or **关于 → 账户**. Sign in through the RhythMC website in the system browser. Maker requests the same OAuth scopes as Charter. This version only reads your account profile after login; it does not list, publish, or manage works, and it does not store refresh tokens. The session is kept in memory and ends when you log out, quit Minecraft, or the access token expires. Minecraft credentials are not used.

The RhythMC site administrator must register a **public native OAuth client** for Maker (default ID `rhythmc-maker`, or pass `-Drhythmc.maker.oauthClientId=<registered-public-id>` as a Java argument). Register `http://127.0.0.1:47811/callback` through `http://127.0.0.1:47815/callback` as exact redirect URIs, with authorization code, PKCE S256, and scopes `openid profile offline_access creator:read creator:publish`. No client secret is used. The default ID currently requires site-side registration.

## Chart backups

In an integrated single-player editor world, select a chart in the chart library and click **备份**. ZIP archives are stored in `<instance>/rhythmc maker/bak` and can be managed from **备份管理** in any world in that instance. Import creates a new chart rather than overwriting an existing one. Use the original game instance directory, not `mods/` or `saves/<world>/`.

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
