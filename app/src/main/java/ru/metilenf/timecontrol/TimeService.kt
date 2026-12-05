package ru.metilenf.timecontrol

import android.os.Process
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal const val TIME_CHANGE_OUTCOME_UNKNOWN = "ERROR: Time change outcome unknown"
private const val TIME_SERVICE_CLEANUP_BLOCKED_REASON = "Time service blocked after command cleanup failure"
internal const val TIME_SERVICE_CLEANUP_BLOCKED = "ERROR: $TIME_SERVICE_CLEANUP_BLOCKED_REASON"

class TimeService : ITimeService.Stub() {

    private data class CommandResult(
        val exitCode: Int?,
        val output: String,
        val processStarted: Boolean = false
    ) {
        val succeeded: Boolean get() = exitCode == 0

        fun format(): String =
            if (exitCode == null) "ERROR: $output" else "Exit code: $exitCode\n$output"
    }

    private var cleanupFailed = false

    @Synchronized
    override fun checkIdentity(): String =
        runCommand("/system/bin/id").format()

    @Synchronized
    override fun getSystemTime(): String =
        runCommand("/system/bin/date").format()

    @Synchronized
    override fun getAutoTime(): String {
        val result = readAutoTime()
        return if (result.succeeded && parseAutoTime(result.output) == null) {
            "ERROR: Unexpected automatic time status"
        } else {
            result.format()
        }
    }

    @Synchronized
    override fun setAutoTime(enabled: Boolean): String {
        val result = writeAutoTime(enabled)
        if (!result.succeeded || !enabled) return result.format()

        val confirmation = confirmAutoTime(true)
        if (!confirmation.succeeded) {
            return "ERROR: Unable to confirm automatic time was enabled\n${confirmation.format()}"
        }

        return result.format()
    }

    @Synchronized
    override fun addTime(hours: Int, tensOfMinutes: Int, minutes: Int): String {
        if (hours !in 0..24 || tensOfMinutes !in 0..5 || minutes !in 0..9) {
            return "ERROR: Invalid time offset"
        }

        val offsetMillis =
            hours.toLong() * 3_600_000L +
            tensOfMinutes.toLong() * 600_000L +
            minutes.toLong() * 60_000L

        if (offsetMillis <= 0L) return "ERROR: Invalid time offset"

        val status = readAutoTime()
        if (!status.succeeded) return status.format()
        val wasAutoTimeEnabled = parseAutoTime(status.output)
            ?: return "ERROR: Unable to determine initial automatic time status"

        if (wasAutoTimeEnabled) {
            val disable = writeAutoTime(false)
            if (!disable.succeeded) return restoreAfterFailure(disable)
            val confirmation = confirmAutoTime(false)
            if (!confirmation.succeeded) return restoreAfterFailure(confirmation)
        }

        val result = try {
            val targetMillis = Math.addExact(System.currentTimeMillis(), offsetMillis)
            runCommand("/system/bin/cmd", "alarm", "set-time", targetMillis.toString())
        } catch (_: ArithmeticException) {
            CommandResult(null, "Target time overflow")
        }

        val diagnostic = if (!result.succeeded && wasAutoTimeEnabled) {
            restoreAfterFailure(result)
        } else {
            result.format()
        }
        return if (result.processStarted && result.exitCode == null) {
            "$TIME_CHANGE_OUTCOME_UNKNOWN\n$diagnostic"
        } else {
            diagnostic
        }
    }

    override fun destroy() {
        Process.killProcess(Process.myPid())
    }

    private fun readAutoTime(): CommandResult =
        runCommand("/system/bin/cmd", "time_detector", "is_auto_detection_enabled")

    private fun writeAutoTime(enabled: Boolean): CommandResult =
        runCommand(
            "/system/bin/cmd", "time_detector", "set_auto_detection_enabled", enabled.toString()
        )

    private fun parseAutoTime(output: String): Boolean? =
        output.lineSequence()
            .map { it.trim() }
            .filter { it == "true" || it == "false" }
            .distinct()
            .singleOrNull()
            ?.toBooleanStrictOrNull()

    private fun confirmAutoTime(expected: Boolean): CommandResult {
        val status = readAutoTime()
        if (!status.succeeded) return status
        return if (parseAutoTime(status.output) == expected) {
            status
        } else {
            CommandResult(null, "Unable to confirm automatic time status: expected $expected")
        }
    }

    private fun restoreAfterFailure(failure: CommandResult): String {
        val interrupted = Thread.interrupted()
        try {
            val change = writeAutoTime(true)
            val restoration = if (change.succeeded) confirmAutoTime(true) else change
            return if (restoration.succeeded) {
                failure.format()
            } else {
                "${failure.format()}\nFailed to restore automatic time:\n${restoration.format()}"
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun runCommand(vararg arguments: String): CommandResult {
        if (cleanupFailed) {
            return CommandResult(
                null,
                "$TIME_SERVICE_CLEANUP_BLOCKED_REASON\nPrevious command cleanup failed; restart the time service"
            )
        }

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        val process = try {
            ProcessBuilder(arguments.toList()).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return commandError(e)
        }

        val output = FutureTask {
            process.inputStream.bufferedReader().use { it.readText() }
        }
        val reader = Thread(output, "time-service-command-output").apply { isDaemon = true }

        var cleanupError: String?
        val result = try {
            reader.start()
            if (process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                val text = output.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
                CommandResult(process.exitValue(), text)
            } else {
                CommandResult(null, "Command timeout")
            }
        } catch (_: TimeoutException) {
            CommandResult(null, "Command timeout while reading output")
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            CommandResult(null, "Command interrupted")
        } catch (e: Exception) {
            commandError(e)
        } finally {
            cleanupError = cleanUp(process, reader)
        }

        val error = cleanupError ?: return result.copy(processStarted = true)
        cleanupFailed = true
        return CommandResult(
            null,
            "$TIME_SERVICE_CLEANUP_BLOCKED_REASON\n$error\nCommand result:\n${result.format()}",
            processStarted = true
        )
    }

    private fun cleanUp(process: java.lang.Process, reader: Thread): String? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        // Process termination and stream close may block in platform code.
        val cleanup = FutureTask {
            if (process.isAlive) process.destroyForcibly()
            val exited = process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
            val streamsClosed = listOf(process.outputStream, process.errorStream, process.inputStream)
                .map { stream -> runCatching { stream.close() }.isSuccess }
                .all { it }
            TimeUnit.NANOSECONDS.timedJoin(reader, deadline - System.nanoTime())

            when {
                !exited -> "Child process did not exit during cleanup"
                !streamsClosed -> "Unable to close command streams"
                reader.isAlive -> "Command output reader did not exit during cleanup"
                else -> null
            }
        }

        var interrupted = Thread.interrupted()
        try {
            Thread(cleanup, "time-service-command-cleanup").apply { isDaemon = true }.start()
            while (true) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return "Command cleanup timeout"
                try {
                    return cleanup.get(remaining, TimeUnit.NANOSECONDS)
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
        } catch (_: TimeoutException) {
            return "Command cleanup timeout"
        } catch (e: Exception) {
            return "Command cleanup failed: ${commandError(e).output}"
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun commandError(e: Exception): CommandResult =
        CommandResult(null, e.cause?.message ?: e.message ?: e.javaClass.simpleName)
}
