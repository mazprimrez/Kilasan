package com.onedayonesecond.health

import android.content.Context
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.MenstruationFlowRecord
import androidx.health.connect.client.records.MenstruationPeriodRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.onedayonesecond.data.PeriodFlow
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

/** Whether Health Connect can be used on this phone at all. */
enum class HealthConnectStatus {
    AVAILABLE,

    /** Installed but too old: the user has to update it from the Play Store first. */
    NEEDS_UPDATE,

    /** Not on this phone and cannot be installed (Android 8 and older, some phones). */
    UNAVAILABLE,
}

/** Everything read for a range of days, before it is summed up by [HealthDaysBuilder]. */
class HealthRead(
    val sessions: List<Session>,
    val kcal: Map<LocalDate, Double>,
    val steps: Map<LocalDate, Long>,
    /** Period records written by other apps (Kilasan's own are left out). */
    val periods: List<PeriodRecord>,
    val flows: List<FlowMark>,
)

/** What each kind of data may be read or written, so a sync touches only what was allowed. */
data class HealthAccess(
    val workouts: Boolean = false,
    val kcal: Boolean = false,
    val steps: Boolean = false,
    val cycle: Boolean = false,
    val writeCycle: Boolean = false,
) {
    val any: Boolean get() = workouts || kcal || steps || cycle
}

/**
 * Health Connect as Kilasan uses it. [HealthConnectSource] is the real one; tests use a
 * fake, so the sync's rules are checked without a phone.
 */
interface HealthData {
    fun status(): HealthConnectStatus

    suspend fun grantedPermissions(): Set<String>

    fun accessOf(granted: Set<String>): HealthAccess

    fun canReadHistory(granted: Set<String>): Boolean

    fun canReadInBackground(granted: Set<String>): Boolean

    /** Reads [from]..[to], whole days in [zone]. Throws when Health Connect says no (permission taken back, busy). */
    suspend fun read(from: LocalDate, to: LocalDate, access: HealthAccess, zone: ZoneId): HealthRead

    /**
     * Makes Kilasan's own period records for [from]..[to] match [days] (the days marked
     * in Kilasan there): Kilasan's earlier records in the range are deleted and new ones
     * written, one period record per run of days and a flow record per day with a flow.
     * Health Connect only lets an app delete what it wrote itself, so another app's
     * records are never touched.
     *
     * @return the period record written for each day.
     */
    suspend fun writeOwnPeriods(from: LocalDate, to: LocalDate, days: Map<LocalDate, PeriodFlow?>, zone: ZoneId): Map<LocalDate, String>
}

/** The only class that talks to Health Connect. */
class HealthConnectSource(private val context: Context) : HealthData {

    override fun status(): HealthConnectStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthConnectStatus.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectStatus.NEEDS_UPDATE
        else -> HealthConnectStatus.UNAVAILABLE
    }

    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    /** For the Settings switches: the system sheet that asks the user. */
    fun requestPermissionsContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    /**
     * What to ask for. Reading older data and reading while the app is closed are extra
     * features some phones lack; they are asked for only where they exist.
     */
    fun permissionsToRequest(): Set<String> = buildSet {
        addAll(DATA_PERMISSIONS)
        if (has(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        if (has(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)) {
            add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
        }
    }

    override suspend fun grantedPermissions(): Set<String> =
        if (status() == HealthConnectStatus.AVAILABLE) client.permissionController.getGrantedPermissions() else emptySet()

    override fun accessOf(granted: Set<String>) = HealthConnectSource.accessOf(granted)

    override fun canReadHistory(granted: Set<String>): Boolean = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted

    override fun canReadInBackground(granted: Set<String>): Boolean =
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted

    override suspend fun read(from: LocalDate, to: LocalDate, access: HealthAccess, zone: ZoneId): HealthRead {
        val start = from.atStartOfDay(zone).toInstant()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(start, end)
        val own = context.packageName

        val sessions = if (!access.workouts) emptyList() else readAll(ExerciseSessionRecord::class, range).map {
            Session(
                id = it.metadata.id,
                span = TimeSpan(it.startTime, it.endTime, it.startZoneOffset),
                type = ExerciseKinds.nameOf(it.exerciseType),
                source = it.metadata.dataOrigin.packageName,
            )
        }
        // Health Connect adds up calories and steps from every app without counting any twice.
        val slices = if (!access.kcal && !access.steps) emptyList() else client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = buildSet {
                    if (access.kcal) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                    if (access.steps) add(StepsRecord.COUNT_TOTAL)
                },
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val kcal = if (!access.kcal) emptyMap() else slices.associate {
            it.startTime.toLocalDate() to (it.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories ?: 0.0)
        }
        val steps = if (!access.steps) emptyMap() else slices.associate {
            it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L)
        }
        val periods = if (!access.cycle) emptyList() else readAll(MenstruationPeriodRecord::class, range)
            .filter { it.metadata.dataOrigin.packageName != own }
            .map { PeriodRecord(it.metadata.id, TimeSpan(it.startTime, it.endTime, it.startZoneOffset)) }
        val flows = if (!access.cycle) emptyList() else readAll(MenstruationFlowRecord::class, range)
            .filter { it.metadata.dataOrigin.packageName != own }
            .map { FlowMark(it.metadata.id, it.time, it.zoneOffset, flowOf(it.flow)) }
        return HealthRead(sessions, kcal, steps, periods, flows)
    }

    override suspend fun writeOwnPeriods(
        from: LocalDate,
        to: LocalDate,
        days: Map<LocalDate, PeriodFlow?>,
        zone: ZoneId,
    ): Map<LocalDate, String> {
        val range = TimeRangeFilter.between(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant())
        // Only Kilasan's own records: Health Connect refuses to delete another app's.
        client.deleteRecords(MenstruationPeriodRecord::class, range)
        client.deleteRecords(MenstruationFlowRecord::class, range)
        val runs = HealthDaysBuilder.runs(days.keys)
        if (runs.isEmpty()) return emptyMap()
        val periodRecords = runs.map { run ->
            val start = run.start.atStartOfDay(zone)
            val end = run.endInclusive.plusDays(1).atStartOfDay(zone)
            MenstruationPeriodRecord(
                startTime = start.toInstant(),
                startZoneOffset = start.offset,
                endTime = end.toInstant(),
                endZoneOffset = end.offset,
                metadata = Metadata.manualEntry(clientRecordId = "kilasan-period-${run.start}"),
            )
        }
        val flowRecords = days.filterValues { it != null }.map { (date, flow) ->
            val noon = date.atTime(12, 0).atZone(zone)
            MenstruationFlowRecord(
                time = noon.toInstant(),
                zoneOffset = noon.offset,
                metadata = Metadata.manualEntry(clientRecordId = "kilasan-flow-$date"),
                flow = flowNumber(flow),
            )
        }
        val ids = client.insertRecords(periodRecords + flowRecords).recordIdsList
        return runs.zip(ids.take(runs.size)).flatMap { (run, id) ->
            generateSequence(run.start) { d -> d.plusDays(1).takeIf { !it.isAfter(run.endInclusive) } }.map { it to id }.toList()
        }.toMap()
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, range: TimeRangeFilter): List<T> {
        val records = mutableListOf<T>()
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(type, range, pageToken = token))
            records += page.records
            token = page.pageToken?.takeIf { it.isNotEmpty() }
        } while (token != null)
        return records
    }

    private fun has(feature: Int): Boolean =
        status() == HealthConnectStatus.AVAILABLE &&
            client.features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    companion object {

        private fun read(type: KClass<out Record>) = HealthPermission.getReadPermission(type)

        private fun write(type: KClass<out Record>) = HealthPermission.getWritePermission(type)

        /** The kinds of data Kilasan uses. Each one can be allowed or refused on its own. */
        val DATA_PERMISSIONS: Set<String> = setOf(
            read(ExerciseSessionRecord::class),
            read(ActiveCaloriesBurnedRecord::class),
            read(StepsRecord::class),
            read(MenstruationPeriodRecord::class),
            read(MenstruationFlowRecord::class),
            write(MenstruationPeriodRecord::class),
            write(MenstruationFlowRecord::class),
        )

        fun accessOf(granted: Set<String>) = HealthAccess(
            workouts = read(ExerciseSessionRecord::class) in granted,
            kcal = read(ActiveCaloriesBurnedRecord::class) in granted,
            steps = read(StepsRecord::class) in granted,
            cycle = read(MenstruationPeriodRecord::class) in granted || read(MenstruationFlowRecord::class) in granted,
            writeCycle = write(MenstruationPeriodRecord::class) in granted,
        )

        fun flowOf(flow: Int): PeriodFlow? = when (flow) {
            MenstruationFlowRecord.FLOW_LIGHT -> PeriodFlow.LIGHT
            MenstruationFlowRecord.FLOW_MEDIUM -> PeriodFlow.MEDIUM
            MenstruationFlowRecord.FLOW_HEAVY -> PeriodFlow.HEAVY
            else -> null
        }

        fun flowNumber(flow: PeriodFlow?): Int = when (flow) {
            PeriodFlow.LIGHT -> MenstruationFlowRecord.FLOW_LIGHT
            PeriodFlow.MEDIUM -> MenstruationFlowRecord.FLOW_MEDIUM
            PeriodFlow.HEAVY -> MenstruationFlowRecord.FLOW_HEAVY
            null -> MenstruationFlowRecord.FLOW_UNKNOWN
        }
    }
}
