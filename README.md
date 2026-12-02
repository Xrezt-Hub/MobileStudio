# Mobile Studio

**Roblox Development Environment** for Android: write Luau scripts for Roblox on your phone.

> Not affiliated with, endorsed by, or sponsored by Roblox Corporation.

This is an early, honest foundation (Phase 1). It is a native Android app (Kotlin, no WebView). Only
the features listed under **Working** exist; everything else is on the roadmap and is **not** in the app.

## Status

| Area | Status |
|---|---|
| Dashboard: welcome, templates, recent projects, recent scripts, developer links | Implemented |
| Project manager: create, rename, delete, duplicate, export/import `.zip`, backups, recents | Implemented |
| Luau editor: syntax highlighting, line numbers, tabs, find & replace, auto-indent, bracket matching, error markers, formatter, autocomplete chips, autosave, import/export, clipboard, key toolbar | Implemented |
| ServerScript / LocalScript / ModuleScript | Implemented (stored as `.server.luau`, `.client.luau`, `.luau`) |
| Settings: Dark / Light / AMOLED, accent colour, font size, indent, autocomplete, autosave delay, storage, About | Implemented |
| `.rbxl` / `.rbxlx` import | **Not yet** (needs a Roblox file parser; Phase 2) |
| Explorer, Properties, 3D viewport, Part/Terrain editor | **Not yet** (Phases 2–3) |
| AI assistant, console/validation tools, asset manager, plugins | **Not yet** (Phase 4) |
| Playtest | **Not available**: there is no execution environment for Roblox games on Android |
| Update checker | **Not yet** |

### Honest limits

- **Error checking is structural**, not a type checker: it finds unterminated strings/comments, mismatched
  brackets and unbalanced `function/if/do/repeat` blocks. A script it accepts can still be wrong.
- **Autocomplete** uses a curated list (keywords, Roblox globals, common libraries/services) plus words in
  the script. It is not the full Roblox API.
- **"Glass" panels** are translucent fills with hairline borders, not real background blur (not available on
  all supported Android versions).
- Projects live in app-private storage. Use **Export** to keep a copy; uninstalling the app removes them.

## Project format

A project is a folder of plain files, using the same suffix convention as Rojo:

```
<project>/project.properties
<project>/src/ServerScriptService/Main.server.luau     Script
<project>/src/StarterPlayerScripts/Client.client.luau  LocalScript
<project>/src/ReplicatedStorage/Shared.luau            ModuleScript
```

Export produces a `.zip` of that folder. Importing accepts those zips (or any zip containing `.lua`/`.luau`
files; path traversal and oversized archives are rejected).

## Architecture

```
app/src/main/java/com/mobilestudio/app/
  core/   ProjectStore (pure java.io, unit-tested), AppSettings
  luau/   LuauLexer, LuauChecker, LuauFormatter, Completions   (pure Kotlin, unit-tested)
  ui/     DashboardActivity, EditorActivity, SettingsActivity, CodeEditText, Palette, Ui
```

`core/ProjectStore` and everything in `luau/` have no Android dependencies, so they are tested on the JVM.

## Building

Requirements: Android Studio (AGP 9.5, compile SDK 37) and JDK 25 (Gradle can fetch it).

```sh
./gradlew :app:testDebugUnitTest   # JVM tests
./gradlew :app:assembleDebug       # APK in app/build/outputs/apk/debug/
```

## Roadmap

1. **Phase 1 (this branch):** foundation, dashboard, project manager, Luau editor.
2. **Phase 2:** Explorer, Properties editor, `.rbxlx` parsing (then `.rbxl` binary).
3. **Phase 3:** 3D viewport (OpenGL ES), camera, part editor, transforms.
4. **Phase 4:** AI assistant (user-supplied API key, stored on device only), validation/console, assets, plugins.
5. **Phase 5:** performance pass, animations, accessibility, release prep.

## License

MIT, see [LICENSE](LICENSE).
