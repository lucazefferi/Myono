package app.hybrx.health

import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.getcapacitor.*
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Foreground summaries only. No route, write, raw-sample or background API crosses the bridge. */
@CapacitorPlugin(name = "HybrxHealth")
class HybrxHealthPlugin : Plugin() {
    private enum class ReadKind { STEPS, WORKOUTS }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stepPermissions = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private val workoutPermissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(PowerRecord::class),
        HealthPermission.getReadPermission(StepsCadenceRecord::class),
        HealthPermission.getReadPermission(CyclingPedalingCadenceRecord::class),
        HealthPermission.getReadPermission(ElevationGainedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
    )
    private lateinit var launcher: ActivityResultLauncher<Set<String>>
    private var pending: PluginCall? = null
    private var pendingKind: ReadKind? = null
    private var deadline: Job? = null
    private var readJob: Job? = null

    override fun load() {
        launcher = bridge.registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
            scope.launch {
                val call = pending ?: return@launch
                try {
                    val granted = HealthConnectClient.getOrCreate(context)
                        .permissionController.getGrantedPermissions()
                    continueRead(call, granted)
                } catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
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
    private data class WorkoutWindow(val start: Instant, val end: Instant)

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

    private fun workoutWindow(call: PluginCall): WorkoutWindow {
        val input = call.getObject("window") ?: error("Missing workout window")
        val start = Instant.parse(input.getString("start"))
        val end = Instant.parse(input.getString("end"))
        val now = Instant.now()
        require(end > start && Duration.between(start, end) <= Duration.ofDays(31))
        require(start >= now.minus(Duration.ofDays(31)) && end <= now.plusSeconds(300))
        return WorkoutWindow(start, end)
    }

    @PluginMethod
    fun readSteps(call: PluginCall) {
        try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.STEPS, stepPermissions)
    }

    @PluginMethod
    fun readWorkouts(call: PluginCall) {
        try { workoutWindow(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.WORKOUTS, workoutPermissions)
    }

    private fun beginRead(call: PluginCall, kind: ReadKind, requested: Set<String>) {
        scope.launch {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@launch }
            if (pending != null) { call.reject("Read already active", "BUSY"); return@launch }
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
                call.reject("Health unavailable", "UNAVAILABLE"); return@launch
            }
            pending = call
            pendingKind = kind
            deadline = scope.launch { delay(120_000); cancel("TIMEOUT") }
            try {
                val granted = HealthConnectClient.getOrCreate(context)
                    .permissionController.getGrantedPermissions()
                if (granted.containsAll(requested)) continueRead(call, granted)
                else launcher.launch(requested)
            } catch (_: Exception) { cancel("READ_FAILED") }
        }
    }

    private fun continueRead(call: PluginCall, granted: Set<String>) {
        when (pendingKind) {
            ReadKind.STEPS -> if (granted.containsAll(stepPermissions)) readStepsNow(call)
                else cancel("PERMISSION")
            ReadKind.WORKOUTS -> {
                val required = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
                if (required in granted) readWorkoutsNow(call, granted) else cancel("PERMISSION")
            }
            null -> cancel("READ_FAILED")
        }
    }

    private fun readStepsNow(call: PluginCall) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        check(client.permissionController.getGrantedPermissions().containsAll(stepPermissions))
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
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("days", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    private fun readWorkoutsNow(call: PluginCall, granted: Set<String>) {
        readJob = scope.launch {
            try {
                val window = workoutWindow(call)
                val rows = withTimeout(90_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        val response = client.readRecords(ReadRecordsRequest(
                            recordType = ExerciseSessionRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(window.start, window.end),
                            ascendingOrder = false,
                            pageSize = 100
                        ))
                        val output = JSArray()
                        for (session in response.records) {
                            if (session.startTime < window.start || session.endTime > window.end ||
                                session.endTime <= session.startTime ||
                                Duration.between(session.startTime, session.endTime) > Duration.ofDays(7)) continue
                            val id = session.metadata.id
                            if (!id.matches(Regex("[A-Za-z0-9._:-]{1,120}"))) continue
                            val aggregate = client.aggregate(AggregateRequest(
                                metrics = workoutMetrics(granted),
                                timeRangeFilter = TimeRangeFilter.between(session.startTime, session.endTime),
                                dataOriginFilter = setOf(session.metadata.dataOrigin)
                            ))
                            val row = JSObject()
                                .put("externalId", id)
                                .put("startTime", session.startTime.toString())
                                .put("endTime", session.endTime.toString())
                                .put("sportType", sport(session.exerciseType))
                            session.title?.take(120)?.let { row.put("title", it) }
                            session.metadata.dataOrigin.packageName.takeIf {
                                it.matches(Regex("[A-Za-z0-9._-]{1,200}"))
                            }?.let { row.put("originalAppId", it) }
                            session.metadata.lastModifiedTime.takeIf { it > Instant.EPOCH }
                                ?.let { row.put("providerModifiedAt", it.toString()) }

                            aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.seconds
                                ?.takeIf { it in 1..Duration.between(session.startTime, session.endTime).seconds }
                                ?.let { row.put("movingTimeSeconds", it.toInt()) }
                            aggregate[DistanceRecord.DISTANCE_TOTAL]?.inMeters
                                ?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000 }
                                ?.let { row.put("distanceMeters", it) }
                            aggregate[HeartRateRecord.BPM_AVG]?.takeIf { it in 20L..300L }
                                ?.let { row.put("averageHeartRate", it.toInt()) }
                            aggregate[HeartRateRecord.BPM_MAX]?.takeIf { it in 20L..300L }
                                ?.let { row.put("maxHeartRate", it.toInt()) }
                            aggregate[PowerRecord.POWER_AVG]?.inWatts
                                ?.takeIf { it.isFinite() && it in 1.0..5000.0 }
                                ?.let { row.put("averagePowerWatts", it.toInt()) }
                            aggregate[PowerRecord.POWER_MAX]?.inWatts
                                ?.takeIf { it.isFinite() && it in 1.0..5000.0 }
                                ?.let { row.put("maxPowerWatts", it.toInt()) }
                            val cadence = if (sport(session.exerciseType) == "CYCLING")
                                aggregate[CyclingPedalingCadenceRecord.RPM_AVG]
                            else aggregate[StepsCadenceRecord.RATE_AVG]
                            cadence?.takeIf { it.isFinite() && it > 0 && it <= 500 }
                                ?.let { row.put("averageCadenceSpm", it) }
                            aggregate[ElevationGainedRecord.ELEVATION_GAINED_TOTAL]?.inMeters
                                ?.takeIf { it.isFinite() && it in 0.0..100_000.0 }
                                ?.let { row.put("elevationGainMeters", it) }
                            aggregate[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                                ?.takeIf { it.isFinite() && it in 1.0..50_000.0 }
                                ?.let { row.put("calories", it.toInt()) }
                            output.put(row)
                        }
                        output
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("workouts", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    private fun workoutMetrics(granted: Set<String>): Set<AggregateMetric<*>> = buildSet {
        add(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)
        if (HealthPermission.getReadPermission(DistanceRecord::class) in granted)
            add(DistanceRecord.DISTANCE_TOTAL)
        if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
            add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX)
        }
        if (HealthPermission.getReadPermission(PowerRecord::class) in granted) {
            add(PowerRecord.POWER_AVG); add(PowerRecord.POWER_MAX)
        }
        if (HealthPermission.getReadPermission(StepsCadenceRecord::class) in granted)
            add(StepsCadenceRecord.RATE_AVG)
        if (HealthPermission.getReadPermission(CyclingPedalingCadenceRecord::class) in granted)
            add(CyclingPedalingCadenceRecord.RPM_AVG)
        if (HealthPermission.getReadPermission(ElevationGainedRecord::class) in granted)
            add(ElevationGainedRecord.ELEVATION_GAINED_TOTAL)
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted)
            add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
    }

    private fun sport(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "RUNNING"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "CYCLING"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "SWIMMING"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "WALKING"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "HIKING"
        ExerciseSessionRecord.EXERCISE_TYPE_BOOT_CAMP,
        ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "STRENGTH"
        else -> "TRAINING"
    }

    private fun finish(call: PluginCall, result: JSObject) {
        if (pending !== call) return
        if (!trustedPage()) { cancel("ORIGIN"); return }
        pending = null; pendingKind = null
        deadline?.cancel(); deadline = null; readJob = null
        call.resolve(result)
    }

    private fun cancel(code: String) {
        val call = pending; pending = null; pendingKind = null
        deadline?.cancel(); deadline = null
        readJob?.cancel(); readJob = null
        call?.reject("Health read stopped", code)
    }

    override fun handleOnDestroy() { cancel("CLOSED"); scope.cancel() }
}
