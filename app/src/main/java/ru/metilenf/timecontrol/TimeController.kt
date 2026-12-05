package ru.metilenf.timecontrol

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import rikka.shizuku.Shizuku

class TimeController {

    private companion object {
        const val CONNECTION_TIMEOUT_MS = 15_000L
        const val TAG = "TimeController"

        // Shizuku 13.1.5 shares the callback cache by service key across Activities.
        var owner: TimeController? = null
        var pendingDetach: ServiceConnection? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val serviceArgs = Shizuku.UserServiceArgs(
        ComponentName(
            "ru.metilenf.timecontrol",
            TimeService::class.java.name
        )
    )
        .daemon(false)
        .processNameSuffix("time_service")
        .version(3)

    private data class ConnectedService(
        val service: ITimeService,
        val attempt: ConnectionAttempt,
        val binder: IBinder,
        val deathRecipient: IBinder.DeathRecipient
    ) {
        fun isAlive(): Boolean =
            !attempt.permissionDenied && attempt.server === Shizuku.getBinder() &&
                attempt.server.isBinderAlive && binder.isBinderAlive
    }

    @Volatile
    private var service: ConnectedService? = null

    // The attempt object is also the generation token. Only the main thread changes it.
    private var attempt: ConnectionAttempt? = null

    var onConnectionChanged: ((Boolean) -> Unit)? = null

    private inner class ConnectionAttempt(val server: IBinder) : ServiceConnection {
        @Volatile
        var permissionDenied = false

        val timeout = Runnable { connectionLost(this) }
        val serverDeath = IBinder.DeathRecipient {
            mainHandler.post { connectionLost(this) }
        }

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            // Let Shizuku finish iterating its callback set before changing the binding.
            mainHandler.post { acceptConnection(this, binder) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            mainHandler.post { connectionLost(this) }
        }
    }

    fun isShizukuAvailable(): Boolean {
        return Shizuku.pingBinder()
    }

    fun hasPermission(): Boolean {
        return isShizukuAvailable() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun requestPermission(requestCode: Int) {
        Shizuku.requestPermission(requestCode)
    }

    fun invalidatePermission(server: IBinder) {
        onMain {
            val current = attempt ?: return@onMain
            if (current.server === server) {
                current.permissionDenied = true
                connectionLost(current)
            }
        }
    }

    fun connect() {
        onMain {
            try {
                connectOnMain()
            } catch (e: Exception) {
                Log.w(TAG, "Unable to connect to Shizuku UserService", e)
                onConnectionChanged?.invoke(false)
            }
        }
    }

    private fun connectOnMain() {
        val server = Shizuku.getBinder() ?: return
        if (!server.isBinderAlive) return
        if (!hasPermission()) {
            invalidatePermission(server)
            return
        }

        val current = attempt
        if (current != null) {
            val connected = service
            if (current.server === server && (connected == null || connected.isAlive())) {
                return
            }
            releaseConnection(current)
        }

        owner?.let { previous ->
            previous.attempt?.let { previous.releaseConnection(it) }
        }
        if (!detachPendingConnection()) {
            onConnectionChanged?.invoke(false)
            return
        }
        if (server !== Shizuku.getBinder() || !server.isBinderAlive) {
            onConnectionChanged?.invoke(false)
            return
        }

        val next = ConnectionAttempt(server)
        owner = this
        attempt = next
        try {
            server.linkToDeath(next.serverDeath, 0)
        } catch (_: RemoteException) {
            releaseConnection(next)
            onConnectionChanged?.invoke(false)
            return
        }

        mainHandler.postDelayed(next.timeout, CONNECTION_TIMEOUT_MS)
        try {
            Shizuku.bindUserService(serviceArgs, next)
        } catch (e: Exception) {
            releaseConnection(next)
            detachPendingConnection()
            throw e
        }
    }

    private fun acceptConnection(source: ConnectionAttempt, binder: IBinder?) {
        if (attempt !== source) return
        if (binder == null || !binder.isBinderAlive ||
            !source.server.isBinderAlive || source.server !== Shizuku.getBinder()
        ) {
            connectionLost(source)
            return
        }
        val permissionGranted = try {
            !source.permissionDenied && hasPermission()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to verify Shizuku permission", e)
            false
        }
        if (!permissionGranted || source.permissionDenied || source.server !== Shizuku.getBinder()) {
            connectionLost(source)
            return
        }

        val previous = service
        if (previous?.binder === binder) return

        val recipient = IBinder.DeathRecipient {
            mainHandler.post {
                if (service?.binder === binder) connectionLost(source)
            }
        }
        try {
            binder.linkToDeath(recipient, 0)
        } catch (_: RemoteException) {
            connectionLost(source)
            return
        }

        if (source.permissionDenied || source.server !== Shizuku.getBinder() || !binder.isBinderAlive) {
            unlinkDeath(binder, recipient)
            connectionLost(source)
            return
        }

        val connected = ITimeService.Stub.asInterface(binder)
        service = ConnectedService(connected, source, binder, recipient)
        previous?.let { unlinkDeath(it.binder, it.deathRecipient) }
        mainHandler.removeCallbacks(source.timeout)
        onConnectionChanged?.invoke(true)
    }

    fun isConnected(): Boolean {
        return liveService() != null
    }

    fun disconnect() {
        onMain {
            val current = attempt ?: return@onMain
            releaseConnection(current)
            try {
                if (current.server === Shizuku.getBinder() && current.server.isBinderAlive) {
                    Shizuku.unbindUserService(serviceArgs, current, true)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to stop Shizuku UserService", e)
            } finally {
                detachPendingConnection()
                onConnectionChanged?.invoke(false)
            }
        }
    }

    private fun connectionLost(source: ConnectionAttempt) {
        if (attempt !== source) return
        releaseConnection(source)
        detachPendingConnection()
        onConnectionChanged?.invoke(false)
    }

    private fun releaseConnection(source: ConnectionAttempt) {
        attempt = null
        if (owner === this) owner = null
        pendingDetach = source
        mainHandler.removeCallbacks(source.timeout)

        val connected = service
        service = null
        connected?.let { unlinkDeath(it.binder, it.deathRecipient) }
        unlinkDeath(source.server, source.serverDeath)
    }

    private fun detachPendingConnection(): Boolean {
        val retired = pendingDetach ?: return true
        if (Shizuku.getBinder()?.isBinderAlive != true) return false

        return try {
            Shizuku.unbindUserService(serviceArgs, retired, false)
            pendingDetach = null
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to detach previous Shizuku callback", e)
            false
        }
    }

    private fun unlinkDeath(binder: IBinder, recipient: IBinder.DeathRecipient) {
        try {
            binder.unlinkToDeath(recipient, 0)
        } catch (_: NoSuchElementException) {
            // The death notification may have already removed the recipient.
        }
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == mainHandler.looper) {
            action()
        } else {
            mainHandler.post { action() }
        }
    }

    private fun liveService(): ConnectedService? {
        val connected = service ?: return null
        if (connected.isAlive()) return connected
        reportConnectionLost(connected)
        return null
    }

    private fun reportConnectionLost(connected: ConnectedService) {
        mainHandler.post {
            if (service === connected) {
                attempt?.let { connectionLost(it) }
            }
        }
    }

    private fun reportPermissionLost(connected: ConnectedService) {
        val rejectedAttempt = connected.attempt
        rejectedAttempt.permissionDenied = true
        mainHandler.post { connectionLost(rejectedAttempt) }
    }

    private fun callService(
        changesTimeByOffset: Boolean = false,
        operation: (ITimeService) -> String
    ): String {
        val connected = liveService() ?: return "ERROR: Service not connected"
        var ipcStarted = false
        fun ipcError(message: String): String {
            val diagnostic = "ERROR: $message"
            return if (changesTimeByOffset && ipcStarted) {
                "$TIME_CHANGE_OUTCOME_UNKNOWN\n$diagnostic"
            } else {
                diagnostic
            }
        }

        return try {
            if (!hasPermission()) {
                reportPermissionLost(connected)
                return "ERROR: Shizuku permission not granted or server unavailable"
            }
            if (service !== connected || !connected.isAlive()) {
                reportConnectionLost(connected)
                return "ERROR: Service connection lost"
            }
            ipcStarted = true
            operation(connected.service)
        } catch (_: DeadObjectException) {
            reportConnectionLost(connected)
            ipcError("Service connection lost")
        } catch (e: SecurityException) {
            reportPermissionLost(connected)
            ipcError("Shizuku access denied: ${e.message ?: e.javaClass.simpleName}")
        } catch (e: Exception) {
            ipcError("${e.message ?: e.javaClass.simpleName}")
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

        return callService(changesTimeByOffset = true) {
            it.addTime(hours, tensOfMinutes, minutes)
        }
    }

    // Возврат к автоматическому времени
    fun restoreTime(): String {
        return setAutoTime(true)
    }
}
