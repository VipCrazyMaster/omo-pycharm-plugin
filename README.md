# OMO Standalone for PyCharm

A small PyCharm plugin that launches the OMO standalone TUI in a terminal editor tab at the
project root. It is a standalone Gradle project; nothing outside this folder is required.

## Supported platform and exact toolchain

| Component | Version |
|---|---|
| PyCharm | 2026.3.1, build `PY-263.8311.194` |
| Plugin compatibility | `sinceBuild = 263`, `untilBuild = 263.*` |
| Gradle | 9.0.0 (wrapper) |
| IntelliJ Platform Gradle Plugin | 2.10.2 |
| Kotlin | 2.1.20, JVM target 17 |
| Build JVM | JetBrains Runtime 25.0.5.1 (`/Applications/PyCharm.app/Contents/jbr/Contents/Home`, `javac 25.0.5.1`) |
| Platform artifact | `python:pycharm-professional:2026.3.1` |

Gradle 9.0.0 runs on this JBR 25 directly; no separate JDK 21 is needed. The build was
verified with:

```bash
export JAVA_HOME=/Applications/PyCharm.app/Contents/jbr/Contents/Home
cd /Volumes/AI-Center/OMO-native/omo-pycharm-plugin
./gradlew --version
```

Two integration notes for this exact pairing:

- PyCharm 2026.3.1 ships Kotlin 2.4 metadata. The mandated Kotlin 2.1.20 compiler is kept,
  with `-Xskip-metadata-version-check` enabled in `build.gradle.kts`; the plugin uses only
  long-stable platform APIs.
- The IPGP 2.10.2 test-framework classpath cannot parse 2026.3.1's `module/namespace`
  descriptor attribute. Resolver tests use plain JUnit, so `testFramework(...)` is not
  requested. `test`, `buildPlugin`, and `verifyPlugin` all work with configuration cache on.
- The verifier's marketplace naming lint rejects any ID containing `pycharm`, so
  `verifyPlugin` passes the documented `-mute TemplateWordInPluginId` switch for the required
  ID `dev.omo.pycharm`.

## Build

```bash
export JAVA_HOME=/Applications/PyCharm.app/Contents/jbr/Contents/Home
cd /Volumes/AI-Center/OMO-native/omo-pycharm-plugin
./gradlew test buildPlugin
```

The installable ZIP is written to:

```
/Volumes/AI-Center/OMO-native/omo-pycharm-plugin/build/distributions/omo-pycharm-plugin-0.1.0.zip
```

`./gradlew verifyPlugin` checks the ZIP against `PY-263.8311.194` and reports it compatible.

## Install

1. PyCharm -> Settings/Preferences -> Plugins.
2. Gear icon -> **Install Plugin from Disk...**.
3. Select `build/distributions/omo-pycharm-plugin-0.1.0.zip`.
4. Restart PyCharm when prompted.

## Use

- The **OMO** icon is in the right tool-window stripe. Clicking it is a pure click-catcher:
  the tool window shows, the launch runs, and the window immediately hides.
- **Tools | Launch OMO Standalone** invokes the same path.
- The TUI opens as a terminal **editor tab** named `OMO`, with argv
  `--omo-side-panel --tui-mode fullscreen` and cwd = the project root.
- Clicking the icon again focuses the existing `OMO` tab instead of spawning a second one.
- Opening a project (or restoring a tool window) never launches the TUI by itself.
- Closing the `OMO` tab terminates its terminal after a short tab-move grace period.

## Launcher resolution

The resolver tries, in order:

1. **Explicit settings path.** If set, it is authoritative. An invalid explicit path is an
   actionable error and the resolver does **not** fall back to anything else.
2. `~/.omo/install.json` `binPath`.
3. `~/.local/bin/omo`.
4. `~/.omo/binary-runtime/<version>/omo`, versions sorted numerically descending
   (`5.1.101` before `5.1.9`).
5. Every `omo` on the IDE-resolved `PATH`.

A candidate is accepted only if a bounded `--version` (8 s) exits 0 and its output contains
`engine: senpi`. This rejects the old OpenCode-plugin CLI, whose `--version` is just `4.19.4`.

On the machine this was developed on:

```text
install.json binPath -> /Users/crazymaster/.local/bin/omo   (stale, missing)
~/.local/bin/omo                                            (missing)
~/.omo/binary-runtime/5.1.101/omo                           (accepted)
PATH omo -> /Users/crazymaster/.nvm/.../bin/omo 4.19.4      (rejected: wrong edition)
```

Resolved launcher:

```text
/Users/crazymaster/.omo/binary-runtime/5.1.101/omo
omo 5.1.101 (engine: senpi 2026.12.6; scheme nodef)
```

For a **`.js` launcher** (for example the repo file
`oh-my-openagent-wt/packages/omo-native/bin/omo.js`), configure an absolute Node path and the
engine root. The resolver then verifies `node <omo.js> --version`, and the launch becomes:

```text
OMO_RUNTIME=node \
OMO_SENPI_PACKAGE_ROOT=/Volumes/AI-Center/OMO-native/senpi/packages/coding-agent \
/absolute/path/to/node /absolute/path/to/omo.js \
  --omo-side-panel --tui-mode fullscreen
```

`OMO_CODING_AGENT_DIR` is added only when the optional agent directory is configured.

## Settings

**Tools | OMO Standalone** provides:

- Launcher path (binary or `.js`)
- Node path (required for `.js`)
- Engine root (required for `.js`, passed as `OMO_SENPI_PACKAGE_ROOT`)
- Agent dir (optional, passed as `OMO_CODING_AGENT_DIR`)

Values are stored per user in the IDE `PropertiesComponent`; no secrets are stored.

## Tests

`./gradlew test` runs 11 plain JUnit tests for `OmoLauncherResolver` with real fixture
executables:

- explicit invalid path fails with no fallback
- stale `~/.omo/install.json` receipt falls through to binary runtime
- valid `install.json` wins over binary runtime
- numeric descending runtime version sort
- bounded `--version` timeout rejection
- wrong-edition `omo` on `PATH` rejection
- valid `PATH` fallback
- exact binary argv/cwd with spaces
- `.js` launcher requires Node and engine root
- exact `.js` argv/environment/cwd
- POSIX single-quote shell escaping

## Verification record

- `./gradlew test`: 11/11 passed.
- `./gradlew buildPlugin`: ZIP produced at the path above.
- `./gradlew verifyPlugin`: `Plugin dev.omo.pycharm:0.1.0 against PY-263.8311.194: Compatible.`
  Five deprecation notices remain by design: the mandated proven
  `TerminalView.createLocalShellWidget` path (2 scheduled-for-removal usages,
  `getInstance`, and `FileEditorManager.openFile`) and the settings browse helper.

## Known limitations

- `TerminalView` is deprecated in this platform but is the proven path requested here; the
  newer `TerminalToolWindowTabsManager` / `NON_SHELL` API is intentionally not used.
- Command/env prefix quoting is POSIX (macOS/Linux). Windows shells are not targeted.
- The plugin does not bundle Kotlin stdlib; it relies on the platform-provided runtime.


## Why a CLI agent inside the IDE

我更推荐在传统 IDE 里用 CLI 的方式使用 AI 编程工具。传统 IDE 负责工程管理：项目结构、跳转、重构、调试、版本控制，这些是它十几年打磨出来的强项；AI Agent 负责编程执行：读代码、改代码、跑测试、给出证据。两者解耦，各自发挥优势。这个插件只做一件事——把 OMO 的终端会话稳稳地放进 PyCharm，让你在熟悉的工程环境里使用它，而不是把 Agent 硬塞进 IDE 的抽象里。

## Install

Build the plugin with `./gradlew buildPlugin`, then install `build/distributions/omo-pycharm-plugin-<version>.zip` through Settings > Plugins > Install Plugin from Disk.

The plugin starts the OMO CLI (`omo --omo-side-panel --tui-mode fullscreen --continue`) in a terminal tab at the project root, so a project with history reopens its most recent session. `Tools > Launch OMO Standalone` opens or focuses that tab.
