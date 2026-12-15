package dev.omo.pycharm.launcher

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Duration

/**
 * User-configured OMO launch settings. Stored per user; contains no secrets.
 */
data class OmoSettings(
    val launcherPath: String = "",
    val nodePath: String = "",
    val engineRoot: String = "",
    val agentDir: String = "",
    val projectPath: String = ""
) {
    /**
     * The directory the TUI starts in: the configured project path when set, otherwise the
     * IDE project root, never an empty string.
     */
    fun resolveWorkingDirectory(projectBasePath: String?, home: String): String {
        val configured = projectPath.trim()
        if (configured.isNotEmpty()) return configured
        return projectBasePath?.takeIf { it.isNotBlank() } ?: home
    }
}

/**
 * A binary or Node `.js` launcher that has passed the `--version` / `engine: senpi` check.
 */
data class OmoInstallation(
    val executable: Path,
    val needsNode: Boolean,
    val nodePath: Path?,
    val versionOutput: String,
    val source: String
)

sealed class OmoResolution {
    data class Success(val installation: OmoInstallation) : OmoResolution()
    data class Failure(val message: String) : OmoResolution()
}

/**
 * Exact process to run. [command] is the argv vector (no shell string building),
 * [environment] is only what the launcher needs, and [workingDirectory] is the project root.
 */
data class OmoLaunchSpec(
    val command: List<String>,
    val environment: Map<String, String>,
    val workingDirectory: String
) {
    /** The single string handed to [org.jetbrains.plugins.terminal.ShellTerminalWidget.executeCommand]. */
    fun toShellCommand(): String {
        val envPart = environment.entries.joinToString(" ") { (key, value) ->
            "$key=${shellQuote(value)}"
        }
        val commandPart = command.joinToString(" ") { shellQuote(it) }
        return if (envPart.isEmpty()) commandPart else "$envPart $commandPart"
    }

    companion object {
        private val SAFE = Regex("[A-Za-z0-9_@%+=:,./-]+")

        fun shellQuote(value: String): String =
            if (SAFE.matches(value)) value else "'" + value.replace("'", "'\\''") + "'"
    }
}

/**
 * Resolves the OMO engine in the required order:
 * explicit settings path, `~/.omo/install.json` binPath, `~/.local/bin/omo`,
 * `~/.omo/binary-runtime/<version>/omo` (numeric descending), then the IDE PATH.
 *
 * A candidate is accepted only when a bounded `--version` exits 0 and prints
 * `engine: senpi`. An invalid explicit path is a hard failure with no fallback.
 */
class OmoLauncherResolver(
    private val home: Path = Paths.get(System.getProperty("user.home")).toAbsolutePath().normalize(),
    private val pathEnv: String? = System.getenv("PATH"),
    private val processRunner: ProcessRunner = DefaultProcessRunner(),
    private val versionTimeout: Duration = Duration.ofSeconds(8)
) {
    private sealed class Evaluation {
        data class Valid(val installation: OmoInstallation) : Evaluation()
        data class Invalid(val reason: String) : Evaluation()
    }

    fun resolve(settings: OmoSettings): OmoResolution {
        val explicit = settings.launcherPath.trim()
        if (explicit.isNotEmpty()) {
            val candidate = absolute(explicit)
            return when (val result = evaluate(candidate, settings)) {
                is Evaluation.Valid -> OmoResolution.Success(
                    result.installation.copy(source = "explicit settings path")
                )
                is Evaluation.Invalid -> OmoResolution.Failure(
                    "Configured launcher path is invalid: $candidate (${result.reason}). " +
                        "Fix Tools | OMO Standalone | Launcher path. " +
                        "No fallback was attempted because an explicit path is set."
                )
            }
        }

        val candidates = ArrayList<Pair<Path, String>>()
        installJsonBinPath()?.let { candidates += it to "~/.omo/install.json binPath" }
        candidates += home.resolve(".local/bin/omo") to "~/.local/bin/omo"
        runtimeCandidates().forEach { candidates += it to "~/.omo/binary-runtime" }
        pathCandidates().forEach { candidates += it to "PATH" }

        for ((candidate, source) in candidates) {
            when (val result = evaluate(candidate, settings)) {
                is Evaluation.Valid -> return OmoResolution.Success(
                    result.installation.copy(source = source)
                )
                is Evaluation.Invalid -> Unit
            }
        }

        return OmoResolution.Failure(
            "No working OMO standalone engine was found. Checked ~/.omo/install.json, " +
                "~/.local/bin/omo, ~/.omo/binary-runtime/* and PATH. " +
                "An engine must exit 0 from `--version` and print `engine: senpi`. " +
                "Set Tools | OMO Standalone | Launcher path to a known engine."
        )
    }

    /**
     * Builds the exact TUI argv/cwd. The TUI is always launched as
     * `--omo-side-panel --tui-mode fullscreen` with cwd = project root.
     */
    fun buildLaunchSpec(
        installation: OmoInstallation,
        settings: OmoSettings,
        workingDirectory: String
    ): OmoLaunchSpec {
        // Resume the newest session in the project, the way the OpenCode plugin reopens its last one;
        // --continue starts a fresh session when the project has none.
        val args = listOf("--omo-side-panel", "--tui-mode", "fullscreen", "--continue", "--no-recommended-models", "--no-hook-status")
        val environment = LinkedHashMap<String, String>()

        val command = if (installation.needsNode) {
            val node = installation.nodePath
                ?: throw IllegalArgumentException("A Node path is required for a .js launcher")
            val engineRoot = settings.engineRoot.trim()
            require(engineRoot.isNotEmpty()) {
                "An engine root is required for a .js launcher (OMO_SENPI_PACKAGE_ROOT)"
            }
            environment["OMO_RUNTIME"] = "node"
            environment["OMO_SENPI_PACKAGE_ROOT"] = engineRoot
            listOf(node.toString(), installation.executable.toString()) + args
        } else {
            listOf(installation.executable.toString()) + args
        }

        val agentDir = settings.agentDir.trim()
        if (agentDir.isNotEmpty()) {
            environment["OMO_CODING_AGENT_DIR"] = agentDir
        }

        return OmoLaunchSpec(command, environment, workingDirectory)
    }

    private fun evaluate(candidate: Path, settings: OmoSettings): Evaluation {
        if (!Files.exists(candidate)) {
            return Evaluation.Invalid("file does not exist")
        }
        if (!Files.isRegularFile(candidate)) {
            return Evaluation.Invalid("not a regular file")
        }

        val isJs = candidate.fileName.toString().endsWith(".js", ignoreCase = true)
        val command: List<String>
        val environment = LinkedHashMap<String, String>()

        if (isJs) {
            val nodeRaw = settings.nodePath.trim()
            if (nodeRaw.isEmpty()) {
                return Evaluation.Invalid("a .js launcher requires the Node path setting")
            }
            val node = absolute(nodeRaw)
            if (!Files.isRegularFile(node) || !Files.isExecutable(node)) {
                return Evaluation.Invalid("Node path is not an executable file: $node")
            }
            if (settings.engineRoot.isBlank()) {
                return Evaluation.Invalid(
                    "a .js launcher requires the engine root setting (OMO_SENPI_PACKAGE_ROOT)"
                )
            }
            command = listOf(node.toString(), candidate.toString(), "--version")
            environment["OMO_RUNTIME"] = "node"
            environment["OMO_SENPI_PACKAGE_ROOT"] = settings.engineRoot.trim()
        } else {
            if (!Files.isExecutable(candidate)) {
                return Evaluation.Invalid("file is not executable")
            }
            command = listOf(candidate.toString(), "--version")
        }

        return when (val result = processRunner.run(command, environment, versionTimeout)) {
            is ProcessResult.TimedOut -> Evaluation.Invalid(
                "--version timed out after ${versionTimeout.toMillis()} ms"
            )
            is ProcessResult.FailedToStart -> Evaluation.Invalid(
                "could not start --version: ${result.message}"
            )
            is ProcessResult.Completed -> {
                when {
                    result.exitCode != 0 -> Evaluation.Invalid(
                        "--version exited with code ${result.exitCode}${snippet(result.output)}"
                    )
                    !ENGINE_MARKER.containsMatchIn(result.output) -> Evaluation.Invalid(
                        "not an OMO standalone engine (--version printed${snippet(result.output)})"
                    )
                    else -> Evaluation.Valid(
                        OmoInstallation(
                            executable = candidate,
                            needsNode = isJs,
                            nodePath = if (isJs) absolute(settings.nodePath.trim()) else null,
                            versionOutput = result.output.trim(),
                            source = "unknown"
                        )
                    )
                }
            }
        }
    }

    private fun installJsonBinPath(): Path? {
        val manifest = home.resolve(".omo").resolve("install.json")
        if (!Files.isRegularFile(manifest)) return null
        val text = runCatching { Files.readString(manifest) }.getOrNull() ?: return null
        val binPath = Regex("\"binPath\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return absolute(binPath)
    }

    private fun runtimeCandidates(): List<Path> {
        val root = home.resolve(".omo").resolve("binary-runtime")
        if (!Files.isDirectory(root)) return emptyList()
        val versions = Files.list(root).use { stream ->
            stream.filter { Files.isDirectory(it) }.toList()
        }
        return versions
            .sortedWith(Comparator { a, b ->
                compareVersions(a.fileName.toString(), b.fileName.toString())
            })
            .map { it.resolve("omo") }
    }

    private fun pathCandidates(): List<Path> {
        val raw = pathEnv ?: return emptyList()
        return raw.split(File.pathSeparatorChar)
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { Paths.get(it).toAbsolutePath().normalize().resolve("omo") }
            .distinct()
            .toList()
    }

    private fun absolute(raw: String): Path {
        val path = Paths.get(raw)
        return (if (path.isAbsolute) path else home.resolve(path)).toAbsolutePath().normalize()
    }

    private fun numericVersion(name: String): List<Int> =
        Regex("\\d+").findAll(name).map { it.value.toInt() }.toList()

    /** Numeric descending (5.1.101 before 5.1.9); ties fall back to lexicographic descending. */
    private fun compareVersions(a: String, b: String): Int {
        val left = numericVersion(a)
        val right = numericVersion(b)
        val size = maxOf(left.size, right.size)
        for (index in 0 until size) {
            val x = left.getOrElse(index) { 0 }
            val y = right.getOrElse(index) { 0 }
            if (x != y) return y.compareTo(x)
        }
        return b.compareTo(a)
    }

    private fun snippet(output: String): String {
        val line = output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: return " no output"
        val clipped = if (line.length > 180) line.take(180) + "..." else line
        return ": $clipped"
    }

    private companion object {
        private val ENGINE_MARKER = Regex("engine\\s*:\\s*senpi", RegexOption.IGNORE_CASE)
    }
}
