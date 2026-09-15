package app.hybrx.health

import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.getcapacitor.*
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Foreground aggregates only. OS permissions and an exact HTTPS origin protect every bridge call. */
@CapacitorPlugin(name = "HybrxHealth")
class HybrxHealthPlugin : Plugin() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val permissions = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private lateinit var launcher: ActivityResultLauncher<Set<String>>
    private var pending: PluginCall? = null
    private var deadline: Job? = null
    private var readJob: Job? = null

    override fun load() {
        launcher = bridge.registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            val call = pending
            if (call != null) {
                if (granted.containsAll(permissions)) read(call) else cancel("PERMISSION")
            }
        }
    }

    private fun trusted(url: Uri?): Boolean {
        val origin = config.getString("origin") ?: return false
        val expected = Uri.parse(origin)
        return url != null && url.scheme == "https" && url.host == expected.host &&
            (if (url.port == -1) 443 else url.port) == (if (expected.port == -1) 443 else expected.port) &&
            url.userInfo == null
    }

    private fun trustedPage() = trusted(bridge.webView.url?.let { Uri.parse(it) })

    override fun shouldOverrideLoad(url: Uri): Boolean? {
        cancel("NAVIGATED")
        if (url.scheme == "https" && url.host == "localhost" && url.port == -1 && url.path == "/offline.html") return false
        if (trusted(url)) return false
        if (url.scheme == "https" && trustedPage()) {
            try { activity.startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: Exception) { }
        }
        return true
    }

    @PluginMethod
    fun status(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val status = HealthConnectClient.getSdkStatus(context)
            call.resolve(JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                .put("available", status == HealthConnectClient.SDK_AVAILABLE)
                .put("updateRequired", status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED))
        }
    }

    private data class Window(val date: String, val start: Instant, val end: Instant)

    private fun windows(call: PluginCall): List<Window> {
        val input = call.getArray("windows") ?: error("Missing windows")
        require(input.length() in 1..7)
        val now = Instant.now()
        val result = (0 until input.length()).map { index ->
            val item = input.getJSONObject(index)
            val date = LocalDate.parse(item.getString("date")).toString()
            val start = Instant.parse(item.getString("start"))
            val end = Instant.parse(item.getString("end"))
            require(end > start && Duration.between(start, end) <= Duration.ofHours(26))
            require(start >= now.minus(Duration.ofDays(8)) && end <= now.plusSeconds(300))
            Window(date, start, end)
        }
        require(result.map { it.date }.toSet().size == result.size)
        return result
    }

    @PluginMethod
    fun readSteps(call: PluginCall) {
        scope.launch {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@launch }
            if (pending != null) { call.reject("Read already active", "BUSY"); return@launch }
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
                call.reject("Health unavailable", "UNAVAILABLE"); return@launch
            }
            try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return@launch }
            pending = call
            deadline = scope.launch { delay(120_000); cancel("TIMEOUT") }
            try {
                val granted = HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
                if (granted.containsAll(permissions)) read(call) else launcher.launch(permissions)
            } catch (_: Exception) { cancel("READ_FAILED") }
        }
    }

    private fun read(call: PluginCall) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        check(client.permissionController.getGrantedPermissions().containsAll(permissions))
                        val result = JSArray()
                        for (window in plan) {
                            // Aggregate uses platform source-priority deduplication; never sum raw records.
                            val total = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL),
                                TimeRangeFilter.between(window.start, window.end)))[StepsRecord.COUNT_TOTAL]
                            if (total != null) {
                                require(total in 0L..200000L)
                                result.put(JSObject().put("date", window.date).put("steps", total))
                            }
                        }
                        result
                    }
                }
                if (pending === call) {
                    if (!trustedPage()) { cancel("ORIGIN"); return@launch }
                    pending = null; deadline?.cancel(); deadline = null
                    call.resolve(JSObject().put("version", 1).put("provider", "HEALTH_CONNECT").put("days", rows))
                }
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    private fun cancel(code: String) {
        val call = pending; pending = null
        deadline?.cancel(); deadline = null
        readJob?.cancel(); readJob = null
        call?.reject("Health read stopped", code)
    }

    override fun handleOnDestroy() { cancel("CLOSED"); scope.cancel() }
}
