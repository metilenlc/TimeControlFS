package ru.metilenf.timecontrol

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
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
                    appendLog(getString(R.string.shizuku_permission_denied))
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
                appendLog(getString(R.string.shizuku_connection_lost))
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
                        appendLog(getString(R.string.shizuku_service_connected))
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
                    appendLog(getString(R.string.shizuku_not_running))
                    updateConnectionStatus(false)
                }

                !controller.hasPermission() -> {
                    controller.invalidatePermission(server)
                    showPermissionRequired()
                    if (allowPermissionRequest) {
                        if (Shizuku.shouldShowRequestPermissionRationale()) {
                            tvShizukuStatus.setText(R.string.shizuku_permission_blocked)
                            appendLog(getString(R.string.shizuku_permission_settings_hint))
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
                    tvShizukuStatus.setText(R.string.shizuku_connecting)

                    controller.connect()
                }
            }
        } catch (e: Exception) {
            clearPermissionRequest()
            appendLog(getString(R.string.connection_error, e.message.toString()))
            updateConnectionStatus(false)
        }
    }

    private fun requestShizukuPermission(server: IBinder) {
        if (server !== Shizuku.getBinder() || !server.isBinderAlive) return

        val requestCode = nextPermissionRequestCode++
        permissionRequestCode = requestCode
        permissionRequestServer = server
        btnConnect.isEnabled = false
        tvShizukuStatus.setText(R.string.shizuku_permission_waiting)
        val timeout = Runnable {
            if (closed || permissionRequestCode != requestCode) return@Runnable

            clearPermissionRequest()
            val message = getString(R.string.shizuku_permission_timeout)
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
        tvShizukuStatus.setText(R.string.shizuku_permission_required)
    }

    private fun updateConnectionStatus(
        connected: Boolean
    ) {

        uiConnected = connected
        tvShizukuStatus.setText(
            if (connected) R.string.shizuku_connected else R.string.shizuku_disconnected
        )

        tvShizukuStatus.setTextColor(
            (if (connected) "#81C995" else "#F28B82").toColorInt()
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
        if (serviceBlocked && cleanupWarningShown && !outcomeUnknown) return

        val unknownOutcomeMessage = getString(R.string.time_outcome_unknown_message)
        val title: Int
        val message: String
        if (serviceBlocked) {
            cleanupWarningShown = true
            title = R.string.time_service_blocked_title
            val blockedMessage = getString(R.string.time_service_blocked_message)
            message = if (outcomeUnknown) {
                getString(R.string.time_service_blocked_with_unknown_outcome, blockedMessage, unknownOutcomeMessage)
            } else {
                blockedMessage
            }
        } else {
            title = R.string.time_outcome_unknown_title
            message = unknownOutcomeMessage
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_ok, null)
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
            getString(R.string.log_entry, timestamp, message)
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
            .setTitle(R.string.settings_title)
            .setItems(
                arrayOf(
                    getString(R.string.settings_diagnostic_log),
                    getString(R.string.settings_check_shizuku_permissions),
                    getString(R.string.about_title)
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

                    2 -> showAbout()
                }
            }
            .setNegativeButton(R.string.dialog_close, null)
            .show()
    }

    private fun showAbout() {
        val dialog = AlertDialog.Builder(this)
        val content = LayoutInflater.from(dialog.context).inflate(R.layout.dialog_about, null)
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        content.findViewById<TextView>(R.id.tvAboutVersion).text =
            getString(R.string.about_version, versionName ?: getString(R.string.about_version_unavailable))

        val email = getString(R.string.about_email_address)
        content.findViewById<TextView>(R.id.tvAboutEmail).text =
            getString(R.string.about_email, email)

        content.findViewById<Button>(R.id.btnAboutEmail).setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO, "mailto:$email".toUri())
            try {
                startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.about_email_app_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        content.findViewById<Button>(R.id.btnAboutCopyEmail).setOnClickListener {
            val clipboard = getSystemService(ClipboardManager::class.java) ?: return@setOnClickListener
            clipboard.setPrimaryClip(ClipData.newPlainText(email, email))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(this, R.string.about_email_copied, Toast.LENGTH_SHORT).show()
            }
        }

        dialog
            .setTitle(R.string.about_title)
            .setView(content)
            .setPositiveButton(R.string.dialog_close, null)
            .show()
    }

    private fun showLog() {

        AlertDialog.Builder(this)
            .setTitle(R.string.log_title)
            .setMessage(
                logBuffer.toString().ifBlank {
                    getString(R.string.log_empty)
                }
            )
            .setNeutralButton(R.string.log_clear) { _, _ ->

                logBuffer.clear()
                tvLog.text = ""
            }
            .setPositiveButton(R.string.dialog_close, null)
            .show()
    }

    private fun saveState() {

        preferences.edit {
            putLong("total_offset", totalOffsetMinutes)
            putInt("hours", npHours.value)
            putInt("tens", npTensMinutes.value)
            putInt("minutes", npMinutes.value)
        }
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