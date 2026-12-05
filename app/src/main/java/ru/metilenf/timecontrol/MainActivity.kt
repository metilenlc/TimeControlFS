package ru.metilenf.timecontrol

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private companion object {
        const val PERMISSION_TIMEOUT_MS = 60_000L
        var nextPermissionRequestCode = 1001
    }

    private val controller = TimeController()
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var tvShizukuStatus: TextView
    private lateinit var tvSystemTime: TextView
    private lateinit var tvSystemDate: TextView
    private lateinit var tvTotalOffset: TextView
    private lateinit var tvLog: TextView

    private lateinit var btnConnect: Button
    private lateinit var btnAddTime: Button
    private lateinit var btnRestoreTime: Button
    private lateinit var btnSettings: Button

    private lateinit var swAutoTime: Switch

    private lateinit var npHours: CompactNumberPicker
    private lateinit var npTensMinutes: CompactNumberPicker
    private lateinit var npMinutes: CompactNumberPicker

    private var totalOffsetMinutes = 0L
    private var updatingSwitch = false
    private var busy = false
    private var cleanupWarningShown = false
    private var closed = false
    private var uiConnected = false
    private var permissionRequestCode: Int? = null
    private var permissionRequestServer: IBinder? = null
    private var permissionTimeout: Runnable? = null

    private val logBuffer = StringBuilder()

    private val preferences by lazy {
        getSharedPreferences("time_control", MODE_PRIVATE)
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000)
        }
    }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            runOnUiThread {
                val server = permissionRequestServer
                if (closed || requestCode != permissionRequestCode || server == null ||
                    server !== Shizuku.getBinder() || !server.isBinderAlive
                ) return@runOnUiThread

                clearPermissionRequest()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    connectShizuku()
                } else {
                    controller.invalidatePermission(server)
                    appendLog("Разрешение Shizuku отклонено")
                    showPermissionRequired()
                }
            }
        }

    private val binderReceivedListener =
        Shizuku.OnBinderReceivedListener {
            runOnUiThread {
                if (closed) return@runOnUiThread
                val server = Shizuku.getBinder()
                if (permissionRequestServer != null && permissionRequestServer !== server) {
                    clearPermissionRequest()
                }
                connectShizuku()
            }
        }

    private val binderDeadListener =
        Shizuku.OnBinderDeadListener {
            runOnUiThread {
                if (closed) return@runOnUiThread

                val server = Shizuku.getBinder()
                if (server?.isBinderAlive == true) {
                    if (permissionRequestServer != null && permissionRequestServer !== server) {
                        clearPermissionRequest()
                        connectShizuku()
                    }
                    return@runOnUiThread
                }

                clearPermissionRequest()
                appendLog("Соединение с Shizuku потеряно")
                updateConnectionStatus(false)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(
            findViewById(R.id.main)
        ) { view, insets ->

            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
            )

            view.setPadding(
                bars.left,
                bars.top,
                bars.right,
                bars.bottom
            )

            insets
        }

        initializeViews()
        initializePickers()
        loadState()
        initializeButtons()

        controller.onConnectionChanged = { connected ->
            runOnUiThread {
                if (!closed) {
                    updateConnectionStatus(connected)

                    if (connected) {
                        appendLog("Служба подключена")
                        refreshAutoTime()
                    }
                }
            }
        }

        updateSelectedOffset()
        updateTotalOffset()
        updateConnectionStatus(false)

        Shizuku.addRequestPermissionResultListener(
            permissionListener
        )

        Shizuku.addBinderDeadListener(
            binderDeadListener
        )

        Shizuku.addBinderReceivedListenerSticky(
            binderReceivedListener
        )

        handler.post(clockRunnable)
    }

    private fun initializeViews() {

        tvShizukuStatus =
            findViewById(R.id.tvShizukuStatus)

        tvSystemTime =
            findViewById(R.id.tvSystemTime)

        tvSystemDate =
            findViewById(R.id.tvSystemDate)

        tvTotalOffset =
            findViewById(R.id.tvTotalOffset)

        tvLog =
            findViewById(R.id.tvLog)

        btnConnect =
            findViewById(R.id.btnConnect)

        btnAddTime =
            findViewById(R.id.btnAddTime)

        btnRestoreTime =
            findViewById(R.id.btnRestoreTime)

        btnSettings =
            findViewById(R.id.btnSettings)

        swAutoTime =
            findViewById(R.id.swAutoTime)

        npHours =
            findViewById(R.id.npHours)

        npTensMinutes =
            findViewById(R.id.npTensMinutes)

        npMinutes =
            findViewById(R.id.npMinutes)
    }

    private fun initializePickers() {

        npHours.minValue = 0
        npHours.maxValue = 24
        npHours.displayMultiplier = 1
        npHours.wrapSelectorWheel = true

        npTensMinutes.minValue = 0
        npTensMinutes.maxValue = 5
        npTensMinutes.displayMultiplier = 10
        npTensMinutes.wrapSelectorWheel = true

        npMinutes.minValue = 0
        npMinutes.maxValue = 9
        npMinutes.displayMultiplier = 1
        npMinutes.wrapSelectorWheel = true

        val listener: (Int, Int) -> Unit = { _, _ ->
            updateSelectedOffset()
            saveState()
        }

        npHours.setOnValueChangedListener(listener)
        npTensMinutes.setOnValueChangedListener(listener)
        npMinutes.setOnValueChangedListener(listener)
    }

    private fun initializeButtons() {

        btnConnect.setOnClickListener {
            connectShizuku(allowPermissionRequest = true)
        }

        btnAddTime.setOnClickListener {
            addSelectedTime()
        }

        btnRestoreTime.setOnClickListener {
            restoreTime()
        }

        btnSettings.setOnClickListener {
            showSettings()
        }

        swAutoTime.setOnCheckedChangeListener { _, checked ->

            if (!updatingSwitch) {

                executeTask(
                    action = {
                        controller.setAutoTime(checked)
                    },
                    onResult = { result ->

                        appendLog(result)
                        updateClock()
                        refreshAutoTime()
                    }
                )
            }
        }
    }

    private fun connectShizuku(allowPermissionRequest: Boolean = false) {

        if (closed || permissionRequestCode != null) return

        try {
            val server = Shizuku.getBinder()
            when {
                server == null || !server.isBinderAlive -> {
                    appendLog("Shizuku не запущен")
                    updateConnectionStatus(false)
                }

                !controller.hasPermission() -> {
                    controller.invalidatePermission(server)
                    showPermissionRequired()
                    if (allowPermissionRequest) {
                        if (Shizuku.shouldShowRequestPermissionRationale()) {
                            tvShizukuStatus.text = "Shizuku: разрешение заблокировано"
                            appendLog("Разрешите доступ в настройках Shizuku, если список приложений доступен.")
                        } else {
                            requestShizukuPermission(server)
                        }
                    }
                }

                controller.isConnected() -> {
                    updateConnectionStatus(true)
                    refreshAutoTime()
                }

                else -> {
                    tvShizukuStatus.text =
                        "Shizuku: подключение..."

                    controller.connect()
                }
            }
        } catch (e: Exception) {
            clearPermissionRequest()
            appendLog("Ошибка: ${e.message}")
            updateConnectionStatus(false)
        }
    }

    private fun requestShizukuPermission(server: IBinder) {
        if (server !== Shizuku.getBinder() || !server.isBinderAlive) return

        val requestCode = nextPermissionRequestCode++
        permissionRequestCode = requestCode
        permissionRequestServer = server
        btnConnect.isEnabled = false
        tvShizukuStatus.text = "Shizuku: ожидание разрешения..."
        val timeout = Runnable {
            if (closed || permissionRequestCode != requestCode) return@Runnable

            clearPermissionRequest()
            val message = "Shizuku: нет ответа на запрос разрешения"
            tvShizukuStatus.text = message
            appendLog(message)
        }
        permissionTimeout = timeout
        handler.postDelayed(timeout, PERMISSION_TIMEOUT_MS)
        controller.requestPermission(requestCode)
    }

    private fun clearPermissionRequest() {
        permissionTimeout?.let { handler.removeCallbacks(it) }
        permissionTimeout = null
        permissionRequestCode = null
        permissionRequestServer = null
        btnConnect.isEnabled = true
    }

    private fun showPermissionRequired() {
        updateConnectionStatus(false)
        tvShizukuStatus.text = "Shizuku: требуется разрешение"
    }

    private fun updateConnectionStatus(
        connected: Boolean
    ) {

        uiConnected = connected
        tvShizukuStatus.text = if (connected) {
            "Shizuku: OK"
        } else {
            "Shizuku: нет связи"
        }

        tvShizukuStatus.setTextColor(
            android.graphics.Color.parseColor(
                if (connected) "#81C995" else "#F28B82"
            )
        )

        btnConnect.visibility = if (connected) {
            View.GONE
        } else {
            View.VISIBLE
        }

        updateControls()
    }

    private fun updateControls() {

        val available =
            uiConnected && controller.isConnected() && !busy

        btnAddTime.isEnabled =
            available && selectedMinutes() > 0

        btnRestoreTime.isEnabled = available
        swAutoTime.isEnabled = available

        npHours.isEnabled = !busy
        npTensMinutes.isEnabled = !busy
        npMinutes.isEnabled = !busy
    }

    private fun updateClock() {

        val now = Date()

        tvSystemTime.text = SimpleDateFormat(
            "HH:mm:ss",
            Locale.getDefault()
        ).format(now)

        tvSystemDate.text = SimpleDateFormat(
            "dd.MM.yyyy",
            Locale.getDefault()
        ).format(now)
    }

    private fun selectedMinutes(): Long {

        return npHours.value.toLong() * 60L +
            npTensMinutes.value.toLong() * 10L +
            npMinutes.value.toLong()
    }

    private fun formatOffset(minutes: Long): String {

        return String.format(
            Locale.ROOT,
            "+%02d:%02d",
            minutes / 60,
            minutes % 60
        )
    }

    private fun updateSelectedOffset() {

        btnAddTime.text =
            formatOffset(selectedMinutes())

        updateControls()
    }

    private fun updateTotalOffset() {

        tvTotalOffset.text =
            formatOffset(totalOffsetMinutes)
    }

    private fun addSelectedTime() {

        val hours = npHours.value
        val tens = npTensMinutes.value
        val minutes = npMinutes.value
        val offset = selectedMinutes()

        if (offset <= 0L) return

        executeTask(
            action = {
                controller.addTime(
                    hours,
                    tens,
                    minutes
                )
            },
            onResult = { result ->

                appendLog(result)

                if (isSuccessful(result)) {

                    totalOffsetMinutes += offset

                    updateTotalOffset()
                    updateClock()
                    saveState()
                }

                refreshAutoTime()
            }
        )
    }

    private fun restoreTime() {

        executeTask(
            action = {
                controller.restoreTime()
            },
            onResult = { result ->

                appendLog(result)

                if (isSuccessful(result)) {

                    totalOffsetMinutes = 0L
                    npHours.value = 0
                    npTensMinutes.value = 0
                    npMinutes.value = 0

                    updateSelectedOffset()

                    updateTotalOffset()
                    updateClock()
                    saveState()
                }

                refreshAutoTime()
            }
        )
    }

    private fun refreshAutoTime() {

        if (closed || !controller.isConnected()) return

        executeTask(
            action = {
                controller.getAutoTime()
            },
            onResult = { result ->

                val value = result
                    .lineSequence()
                    .map { it.trim() }
                    .firstOrNull {
                        it == "true" || it == "false"
                    }

                if (isSuccessful(result) && value != null) {

                    updatingSwitch = true

                    swAutoTime.isChecked =
                        value == "true"

                    updatingSwitch = false

                } else {
                    appendLog(result)
                }
            }
        )
    }

    private fun executeTask(
        action: () -> String,
        onResult: (String) -> Unit
    ) {

        if (closed || busy ||
            !controller.isConnected()
        ) return

        busy = true
        updateControls()

        executor.execute {

            val result = try {
                action()
            } catch (e: Exception) {
                "ERROR: ${e.message}"
            }

            handler.post {

                if (!closed) {

                    busy = false

                    onResult(result)
                    showOperationWarning(result)
                    updateControls()
                }
            }
        }
    }

    private fun showOperationWarning(result: String) {
        if (isSuccessful(result)) {
            cleanupWarningShown = false
            return
        }

        val outcomeUnknown = result.startsWith(TIME_CHANGE_OUTCOME_UNKNOWN)
        val serviceBlocked = result.lineSequence().any { it == TIME_SERVICE_CLEANUP_BLOCKED }
        if (!outcomeUnknown && !serviceBlocked) return
        if (serviceBlocked && cleanupWarningShown) return

        val unknownOutcomeMessage =
            "Системное время могло измениться. Общий сдвиг не обновлён. " +
                "Проверьте системные часы перед повторным прибавлением времени."
        val title: String
        val message: String
        if (serviceBlocked) {
            cleanupWarningShown = true
            title = "Служба времени заблокирована"
            val blockedMessage =
                "Выполнение команд заблокировано после ошибки очистки процесса. " +
                    "Проверьте автоматическое время в системных настройках Android. " +
                    "Закройте и снова откройте Time Control FS. Если ошибка сохраняется, перезапустите Shizuku"
            message = if (outcomeUnknown) "$blockedMessage\n\n$unknownOutcomeMessage" else blockedMessage
        } else {
            title = "Результат не подтверждён"
            message = unknownOutcomeMessage
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun isSuccessful(result: String): Boolean {

        return result.lineSequence()
            .firstOrNull()
            ?.trim() == "Exit code: 0"
    }

    private fun appendLog(message: String) {

        val timestamp = SimpleDateFormat(
            "HH:mm:ss",
            Locale.getDefault()
        ).format(Date())

        logBuffer.appendLine(
            "[$timestamp] $message"
        )

        if (logBuffer.length > 12000) {

            logBuffer.delete(
                0,
                logBuffer.length - 12000
            )
        }

        tvLog.text = logBuffer.toString()
    }

    private fun showSettings() {

        AlertDialog.Builder(this)
            .setTitle("Настройки")
            .setItems(
                arrayOf(
                    "Диагностический журнал",
                    "Проверить полномочия Shizuku"
                )
            ) { _, which ->

                when (which) {

                    0 -> showLog()

                    1 -> executeTask(
                        action = {
                            controller.checkIdentity()
                        },
                        onResult = { result ->
                            appendLog(result)
                            showLog()
                        }
                    )
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun showLog() {

        AlertDialog.Builder(this)
            .setTitle("Журнал выполнения")
            .setMessage(
                logBuffer.toString().ifBlank {
                    "Журнал пуст"
                }
            )
            .setNeutralButton("Очистить") { _, _ ->

                logBuffer.clear()
                tvLog.text = ""
            }
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun saveState() {

        preferences.edit()
            .putLong(
                "total_offset",
                totalOffsetMinutes
            )
            .putInt("hours", npHours.value)
            .putInt("tens", npTensMinutes.value)
            .putInt("minutes", npMinutes.value)
            .apply()
    }

    private fun loadState() {

        totalOffsetMinutes =
            preferences.getLong("total_offset", 0L)

        npHours.value =
            preferences.getInt("hours", 0)
                .coerceIn(0, 24)

        npTensMinutes.value =
            preferences.getInt("tens", 0)
                .coerceIn(0, 5)

        npMinutes.value =
            preferences.getInt("minutes", 0)
                .coerceIn(0, 9)
    }

    override fun onPause() {

        saveState()
        super.onPause()
    }

    override fun onDestroy() {

        closed = true
        clearPermissionRequest()

        handler.removeCallbacksAndMessages(null)

        Shizuku.removeRequestPermissionResultListener(
            permissionListener
        )

        Shizuku.removeBinderReceivedListener(
            binderReceivedListener
        )

        Shizuku.removeBinderDeadListener(
            binderDeadListener
        )

        controller.onConnectionChanged = null

        executor.execute {
            try {
                controller.disconnect()
            } catch (_: Exception) {
            }
        }

        executor.shutdown()

        super.onDestroy()
    }
}