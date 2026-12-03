
package ru.metilenf.timecontrol

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku

class TimeController {

    private var service: ITimeService? = null

    private val serviceArgs = Shizuku.UserServiceArgs(
        ComponentName(
            "ru.metilenf.timecontrol",
            TimeService::class.java.name
        )
    )
        .daemon(false)
        .processNameSuffix("time_service")
        .version(1)

    var onConnectionChanged: ((Boolean) -> Unit)? = null

    private val connection = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?,
            binder: IBinder?
        ) {
            service = ITimeService.Stub.asInterface(binder)
            onConnectionChanged?.invoke(service != null)
        }

        override fun onServiceDisconnected(
            name: ComponentName?
        ) {
            service = null
            onConnectionChanged?.invoke(false)
        }
    }

    // Проверка доступности Shizuku
    fun isShizukuAvailable(): Boolean {
        return Shizuku.pingBinder()
    }

    // Проверка разрешения
    fun hasPermission(): Boolean {
        return isShizukuAvailable() &&
            Shizuku.checkSelfPermission() ==
            PackageManager.PERMISSION_GRANTED
    }

    // Запрос разрешения
    fun requestPermission() {
        if (isShizukuAvailable() && !hasPermission()) {
            Shizuku.requestPermission(1001)
        }
    }

    // Подключение службы
    fun connect() {
        if (hasPermission() && service == null) {
            Shizuku.bindUserService(
                serviceArgs,
                connection
            )
        }
    }

    // Проверка подключения
    fun isConnected(): Boolean {
        return service?.asBinder()?.pingBinder() == true
    }

    // Отключение службы
    fun disconnect() {
        try {
            Shizuku.unbindUserService(
                serviceArgs,
                connection,
                true
            )
        } finally {
            service = null
        }
    }

    // Выполнение команды
    private fun execute(command: String): String {
        return try {
            service?.executeCommand(command)
                ?: "ERROR: Service not connected"
        } catch (e: Exception) {
            "ERROR: ${e.message}"
        }
    }

    // Проверка полномочий
    fun checkIdentity(): String {
        return execute("id")
    }
    // Получение системного времени
    fun getSystemTime(): String {
        return execute("date")
    }

    // Проверка автоматического времени
    fun getAutoTime(): String {
        return execute(
            "cmd time_detector is_auto_detection_enabled"
        )
    }

    // Включение или отключение автовремени
    fun setAutoTime(enabled: Boolean): String {
        return execute(
            "cmd time_detector set_auto_detection_enabled $enabled"
        )
    }

    // Прибавление времени
    fun addTime(
        hours: Int,
        tensOfMinutes: Int,
        minutes: Int
    ): String {

        if (hours < 0 ||
            tensOfMinutes !in 0..5 ||
            minutes !in 0..9
        ) {
            return "ERROR: Invalid time offset"
        }

        val offsetMillis =
            hours.toLong() * 3_600_000L +
            tensOfMinutes.toLong() * 600_000L +
            minutes.toLong() * 60_000L

        if (offsetMillis <= 0L) {
            return "ERROR: Invalid time offset"
        }

        val command =
            "cmd time_detector set_auto_detection_enabled false" +
            " && cmd alarm set-time " +
            "\$(date +%s%3N | awk '{printf \"%.0f\", \$1+$offsetMillis}')"

        return execute(command)
    }

    // Возврат к автоматическому времени
    fun restoreTime(): String {
        return setAutoTime(true)
    }
}
