package app.stepunlock

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object StepRepository {
    val PERMISSIONS = setOf(HealthPermission.getReadPermission(StepsRecord::class))

    fun isAvailable(c: Context) =
        HealthConnectClient.getSdkStatus(c) == HealthConnectClient.SDK_AVAILABLE

    suspend fun hasPermission(c: Context): Boolean =
        isAvailable(c) &&
            HealthConnectClient.getOrCreate(c).permissionController
                .getGrantedPermissions().containsAll(PERMISSIONS)

    /** Reads today's steps (manual entries excluded) into the Wallet. Returns false if not possible. */
    suspend fun sync(c: Context): Boolean {
        if (!hasPermission(c)) return false
        val client = HealthConnectClient.getOrCreate(c)
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        val perSource = HashMap<String, Long>()
        var token: String? = null
        do {
            val res = client.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, Instant.now()),
                    pageToken = token,
                )
            )
            for (r in res.records) {
                if (r.metadata.recordingMethod == Metadata.RECORDING_METHOD_MANUAL_ENTRY) continue
                val src = r.metadata.dataOrigin.packageName
                perSource[src] = (perSource[src] ?: 0L) + r.count
            }
            token = res.pageToken
        } while (token != null)
        // Several apps can report the same walk, so use the largest single source
        Wallet.setSteps(c, (perSource.values.maxOrNull() ?: 0L).toInt())
        return true
    }
}
