package dev.omo.pycharm.launcher

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.TimeUnit

sealed class ProcessResult {
    data class Completed(val exitCode: Int, val output: String) : ProcessResult()
    data object TimedOut : ProcessResult()
    data class FailedToStart(val message: String) : ProcessResult()
}

interface ProcessRunner {
    fun run(command: List<String>, environment: Map<String, String>, timeout: Duration): ProcessResult
}

/**
 * Bounded `--version` probe: exits, times out, or cannot start. Output is small,
 * so it is drained after the process exits; a timeout kills the process forcibly.
 */
class DefaultProcessRunner : ProcessRunner {
    override fun run(
        command: List<String>,
        environment: Map<String, String>,
        timeout: Duration
    ): ProcessResult {
        val builder = ProcessBuilder(command)
        builder.redirectErrorStream(true)
        builder.environment().putAll(environment)

        val process = try {
            builder.start()
        } catch (e: IOException) {
            return ProcessResult.FailedToStart(e.message ?: e.toString())
        }

        val finished = try {
            process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
            return ProcessResult.FailedToStart("interrupted while waiting for --version")
        }

        if (!finished) {
            process.destroyForcibly()
            try {
                process.waitFor(2, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return ProcessResult.TimedOut
        }

        val output = try {
            process.inputStream.readBytes().toString(StandardCharsets.UTF_8)
        } catch (_: IOException) {
            ""
        }
        return ProcessResult.Completed(process.exitValue(), output)
    }
}
