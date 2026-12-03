package ru.metilenf.timecontrol

import android.os.Process
import java.util.concurrent.TimeUnit

class TimeService : ITimeService.Stub() {

    override fun executeCommand(command: String): String {
        return try {
            val process = ProcessBuilder(
                "/system/bin/sh",
                "-c",
                command
            )
                .redirectErrorStream(true)
                .start()

            val output = StringBuilder()

            val readerThread = Thread {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach {
                        output.appendLine(it)
                    }
                }
            }

            readerThread.start()

            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return "ERROR: Command timeout"
            }

            readerThread.join(1000)

            val exitCode = process.exitValue()

            "Exit code: $exitCode\n$output"

        } catch (e: Exception) {
            "ERROR: ${e.message}"
        }
    }

    override fun destroy() {
        Process.killProcess(Process.myPid())
    }
}
