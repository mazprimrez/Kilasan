package com.onedayonesecond.health

import android.content.Context
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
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

/**
 * Everything read for a range of days, before it is summed up by [HealthDaysBuilder]. Only
 * Huawei Health, then Health Sync. Periods are never read: they are logged in Kilasan.
 */
class HealthRead(
    val sessions: List<Session>,
    val kcal: Map<LocalDate, Double>,
    val steps: Map<LocalDate, Long>,
)

/** What each kind of data may be read or written, so a sync touches only what was allowed. */
data class HealthAccess(
    val workouts: Boolean = false,
    val kcal: Boolean = false,
    val steps: Boolean = false,
) {
    val any: Boolean get() = workouts || kcal || steps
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
        val sessions = if (!access.workouts) emptyList() else readAll(ExerciseSessionRecord::class, range).map {
            Session(
                id = it.metadata.id,
                span = TimeSpan(it.startTime, it.endTime, it.startZoneOffset),
                type = ExerciseKinds.nameOf(it.exerciseType),
                source = it.metadata.dataOrigin.packageName,
            )
        }.let { HealthDaysBuilder.fromPreferredSource(it, zone) }
        // Totals per source, summed by Health Connect; each day then takes Huawei Health's, else Health Sync's.
        val slices = if (!access.kcal && !access.steps) {
            emptyMap()
        } else {
            HealthDaysBuilder.SOURCES.associateWith { source ->
                client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = buildSet {
                            if (access.kcal) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                            if (access.steps) add(StepsRecord.COUNT_TOTAL)
                        },
                        timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = setOf(DataOrigin(source)),
                    ),
                )
            }
        }
        val kcal = if (!access.kcal) emptyMap() else HealthDaysBuilder.preferredTotals(
            slices.mapValues { (_, days) ->
                days.associate { it.startTime.toLocalDate() to (it.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories ?: 0.0) }
            },
        )
        val steps = if (!access.steps) emptyMap() else HealthDaysBuilder.preferredTotals(
            slices.mapValues { (_, days) -> days.associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) } },
        )
        return HealthRead(sessions, kcal, steps)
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


        /** The kinds of data Kilasan uses. Each one can be allowed or refused on its own. */
        val DATA_PERMISSIONS: Set<String> = setOf(
            read(ExerciseSessionRecord::class),
            read(ActiveCaloriesBurnedRecord::class),
            read(StepsRecord::class),
        )

        fun accessOf(granted: Set<String>) = HealthAccess(
            workouts = read(ExerciseSessionRecord::class) in granted,
            kcal = read(ActiveCaloriesBurnedRecord::class) in granted,
            steps = read(StepsRecord::class) in granted,
        )

    }
}
