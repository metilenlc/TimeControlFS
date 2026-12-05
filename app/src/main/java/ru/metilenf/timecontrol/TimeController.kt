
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
        .version(2)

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

    private fun callService(operation: (ITimeService) -> String): String {
        val connectedService = service ?: return "ERROR: Service not connected"
        return try {
            operation(connectedService)
        } catch (e: Exception) {
            "ERROR: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    // Проверка полномочий
    fun checkIdentity(): String {
        return callService { it.checkIdentity() }
    }

    // Получение системного времени
    fun getSystemTime(): String {
        return callService { it.getSystemTime() }
    }

    // Проверка автоматического времени
    fun getAutoTime(): String {
        return callService { it.getAutoTime() }
    }

    // Включение или отключение автовремени
    fun setAutoTime(enabled: Boolean): String {
        return callService { it.setAutoTime(enabled) }
    }

    // Прибавление времени
    fun addTime(
        hours: Int,
        tensOfMinutes: Int,
        minutes: Int
    ): String {
        if (hours !in 0..24 ||
            tensOfMinutes !in 0..5 ||
            minutes !in 0..9 ||
            hours + tensOfMinutes + minutes == 0
        ) {
            return "ERROR: Invalid time offset"
        }

        return callService { it.addTime(hours, tensOfMinutes, minutes) }
    }

    // Возврат к автоматическому времени
    fun restoreTime(): String {
        return setAutoTime(true)
    }
}
