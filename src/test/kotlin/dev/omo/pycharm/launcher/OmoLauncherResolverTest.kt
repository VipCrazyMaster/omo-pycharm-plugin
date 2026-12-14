package dev.omo.pycharm.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration

class OmoLauncherResolverTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val senpiVersion = "omo 5.1.101 (engine: senpi 2026.12.6; scheme nodef)"

    @Test
    fun explicitInvalidPathFailsWithoutFallingBack() {
        val home = temp.newFolder("home").toPath()
        installRuntime(home, "5.1.101")
        val missing = home.resolve("missing-omo")

        val resolver = resolver(home, path = "")
        val result = resolver.resolve(OmoSettings(launcherPath = missing.toString()))

        assertTrue(result is OmoResolution.Failure)
        val message = (result as OmoResolution.Failure).message
        assertTrue(message.contains("Configured launcher path is invalid"))
        assertTrue(message.contains("No fallback was attempted"))
    }

    @Test
    fun staleInstallJsonReceiptFallsThroughToBinaryRuntime() {
        val home = temp.newFolder("home").toPath()
        installManifest(home, home.resolve(".local/bin/omo").toString())
        val runtime = installRuntime(home, "5.1.101")

        val result = resolver(home, path = "").resolve(OmoSettings())

        assertTrue(result is OmoResolution.Success)
        val installation = (result as OmoResolution.Success).installation
        assertEquals(runtime, installation.executable)
        assertEquals("~/.omo/binary-runtime", installation.source)
    }

    @Test
    fun validInstallJsonWinsOverBinaryRuntime() {
        val home = temp.newFolder("home").toPath()
        val manifestBinary = executable(
            home.resolve("custom/bin/omo"),
            "#!/bin/sh\necho \"omo 7.0.0 (engine: senpi)\"\n"
        )
        installManifest(home, manifestBinary.toString())
        installRuntime(home, "5.1.101")

        val result = resolver(home, path = "").resolve(OmoSettings())

        assertTrue(result is OmoResolution.Success)
        val installation = (result as OmoResolution.Success).installation
        assertEquals(manifestBinary, installation.executable)
        assertEquals("~/.omo/install.json binPath", installation.source)
    }

    @Test
    fun runtimeVersionsSortNumericallyDescending() {
        val home = temp.newFolder("home").toPath()
        installRuntime(home, "5.1.9")
        installRuntime(home, "5.1.20")
        val newest = installRuntime(home, "5.1.101")

        val result = resolver(home, path = "").resolve(OmoSettings())

        assertTrue(result is OmoResolution.Success)
        assertEquals(newest, (result as OmoResolution.Success).installation.executable)
    }

    @Test
    fun rejectsVersionProbeThatTimesOut() {
        val home = temp.newFolder("home").toPath()
        val slow = executable(home.resolve("slow-omo"), "#!/bin/sh\nsleep 5\necho \"$senpiVersion\"\n")

        val resolver = OmoLauncherResolver(
            home = home,
            pathEnv = "",
            versionTimeout = Duration.ofMillis(250)
        )
        val result = resolver.resolve(OmoSettings(launcherPath = slow.toString()))

        assertTrue(result is OmoResolution.Failure)
        assertTrue((result as OmoResolution.Failure).message.contains("timed out after 250 ms"))
    }

    @Test
    fun rejectsWrongEditionOmoOnPath() {
        val home = temp.newFolder("home").toPath()
        val binDir = temp.newFolder("old-cli-bin").toPath()
        executable(binDir.resolve("omo"), "#!/bin/sh\necho \"4.19.4\"\n")

        val result = resolver(home, path = binDir.toString()).resolve(OmoSettings())

        assertTrue(result is OmoResolution.Failure)
        val message = (result as OmoResolution.Failure).message
        assertTrue(message.contains("engine: senpi"))
    }

    @Test
    fun usesValidPathCandidateWhenNoInstalledEngineExists() {
        val home = temp.newFolder("home").toPath()
        val binDir = temp.newFolder("tools bin").toPath()
        val pathBinary = executable(
            binDir.resolve("omo"),
            "#!/bin/sh\necho \"$senpiVersion\"\n"
        )

        val result = resolver(home, path = binDir.toString()).resolve(OmoSettings())

        assertTrue(result is OmoResolution.Success)
        assertEquals(pathBinary, (result as OmoResolution.Success).installation.executable)
        assertEquals("PATH", result.installation.source)
    }

    @Test
    fun buildsExactBinaryArgvAndWorkingDirectoryForPathsWithSpaces() {
        val home = temp.newFolder("home").toPath()
        val binary = executable(
            home.resolve("engine with spaces/omo"),
            "#!/bin/sh\necho \"$senpiVersion\"\n"
        )
        val project = home.resolve("project with spaces").toString()

        val resolver = resolver(home, path = "")
        val result = resolver.resolve(OmoSettings(launcherPath = binary.toString()))
        assertTrue(result is OmoResolution.Success)

        val spec = resolver.buildLaunchSpec(
            (result as OmoResolution.Success).installation,
            OmoSettings(),
            project
        )

        assertEquals(
            listOf(binary.toString(), "--omo-side-panel", "--tui-mode", "fullscreen"),
            spec.command
        )
        assertEquals(emptyMap<String, String>(), spec.environment)
        assertEquals(project, spec.workingDirectory)
        assertTrue(spec.toShellCommand().contains("'${binary}'"))
        assertTrue(spec.toShellCommand().endsWith("--omo-side-panel --tui-mode fullscreen"))
    }

    @Test
    fun jsLauncherRequiresNodeAndEngineRoot() {
        val home = temp.newFolder("home").toPath()
        val js = home.resolve("omo.js")
        Files.writeString(js, "// omo launcher\n")
        val resolver = resolver(home, path = "")

        val noNode = resolver.resolve(OmoSettings(launcherPath = js.toString()))
        assertTrue(noNode is OmoResolution.Failure)
        assertTrue((noNode as OmoResolution.Failure).message.contains("requires the Node path"))

        val node = executable(home.resolve("bin/node"), "#!/bin/sh\necho \"$senpiVersion\"\n")
        val noRoot = resolver.resolve(
            OmoSettings(launcherPath = js.toString(), nodePath = node.toString())
        )
        assertTrue(noRoot is OmoResolution.Failure)
        assertTrue((noRoot as OmoResolution.Failure).message.contains("requires the engine root"))
    }

    @Test
    fun buildsExactJsLaunchSpecWithNodeEnvironment() {
        val home = temp.newFolder("home").toPath()
        val node = executable(home.resolve("node bin/node"), "#!/bin/sh\necho \"$senpiVersion\"\n")
        val js = home.resolve("engine with spaces/omo.js")
        Files.createDirectories(js.parent)
        Files.writeString(js, "// omo launcher\n")
        val engineRoot = home.resolve("senpi/packages/coding-agent").toString()
        val agentDir = home.resolve("agent dir").toString()
        val project = home.resolve("project with spaces").toString()
        val settings = OmoSettings(
            launcherPath = js.toString(),
            nodePath = node.toString(),
            engineRoot = engineRoot,
            agentDir = agentDir
        )

        val resolver = resolver(home, path = "")
        val result = resolver.resolve(settings)
        assertTrue(result is OmoResolution.Success)
        assertTrue((result as OmoResolution.Success).installation.needsNode)

        val spec = resolver.buildLaunchSpec(result.installation, settings, project)

        assertEquals(
            listOf(
                node.toString(),
                js.toString(),
                "--omo-side-panel",
                "--tui-mode",
                "fullscreen"
            ),
            spec.command
        )
        assertEquals("node", spec.environment["OMO_RUNTIME"])
        assertEquals(engineRoot, spec.environment["OMO_SENPI_PACKAGE_ROOT"])
        assertEquals(agentDir, spec.environment["OMO_CODING_AGENT_DIR"])
        assertEquals(project, spec.workingDirectory)

        val command = spec.toShellCommand()
        assertTrue(command.startsWith("OMO_RUNTIME=node OMO_SENPI_PACKAGE_ROOT="))
        assertTrue(command.contains("OMO_CODING_AGENT_DIR='$agentDir'"))
    }

    @Test
    fun quotesSingleQuotesInShellCommand() {
        assertEquals("'/tmp/a'\\''b/omo'", OmoLaunchSpec.shellQuote("/tmp/a'b/omo"))
        assertEquals("/tmp/plain-1.0/omo", OmoLaunchSpec.shellQuote("/tmp/plain-1.0/omo"))
    }

    private fun resolver(home: Path, path: String): OmoLauncherResolver =
        OmoLauncherResolver(home = home, pathEnv = path, versionTimeout = Duration.ofSeconds(5))

    private fun installRuntime(home: Path, version: String): Path {
        val binary = home.resolve(".omo/binary-runtime/$version/omo")
        return executable(binary, "#!/bin/sh\necho \"$senpiVersion\"\n")
    }

    private fun installManifest(home: Path, binPath: String) {
        val manifest = home.resolve(".omo/install.json")
        Files.createDirectories(manifest.parent)
        Files.writeString(
            manifest,
            """{"schema":1,"method":"standalone","version":"5.1.101","binPath":"$binPath"}"""
        )
    }

    private fun executable(path: Path, contents: String): Path {
        Files.createDirectories(path.parent)
        Files.writeString(path, contents)
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwxr-xr-x"))
        return path
    }
}
