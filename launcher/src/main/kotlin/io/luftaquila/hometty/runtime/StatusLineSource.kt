package io.luftaquila.hometty.runtime

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.SettingsSnapshot
import io.luftaquila.hometty.core.SettingsStore
import io.luftaquila.hometty.core.StatusLines
import io.luftaquila.hometty.core.StatusRow
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.platform.DeviceStatus
import io.luftaquila.hometty.platform.LocationAccess
import io.luftaquila.hometty.platform.NetworkData
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import java.time.ZonedDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** Status line rows with live values, for the home screen and the status line editor. */
@Singleton
class StatusLineSource
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val device: DeviceAccess,
    private val location: LocationAccess,
    private val deviceStatus: DeviceStatus,
    private val network: NetworkData,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The last weather line (or why there is none) and when it was asked for; 0: never. */
    private var weather = ""
    private var weatherAt = 0L
    private var weatherFailed = false
    private var weatherJob: Job? = null

    /** Whether location was allowed at the last ask. */
    private var weatherLocationAllowed = false

    /** Asks for the weather again when due, or at once once location is allowed. */
    private fun refreshWeather(snapshot: SettingsSnapshot) {
        val age = SystemClock.elapsedRealtime() - weatherAt
        if (weatherJob?.isActive == true) return
        val allowed = device.granted(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val newlyAllowed = allowed && !weatherLocationAllowed
        val minutes = if (weatherFailed) 5 else snapshot[Settings.weatherInterval]
        if (weatherAt != 0L && !newlyAllowed && age < minutes * 60_000L) return
        weatherAt = SystemClock.elapsedRealtime()
        weatherLocationAllowed = allowed
        weatherJob =
            scope.launch {
                try {
                    // Not started by the user: no permission dialog every few minutes.
                    val here = location.coordinates(ask = false)
                    weather = network.weather(here.latitude, here.longitude, location.place(here))
                    weatherFailed = false
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    weather = context.message(e)
                    weatherFailed = true
                }
            }
    }

    private suspend fun values(format: String, snapshot: SettingsSnapshot): Map<String, String> {
        if (StatusLines.usesWeather(format)) {
            if (snapshot[Settings.weatherProvider] != "off") refreshWeather(snapshot)
            else {
                // Off: nothing is fetched, and turning it on again fetches at once.
                weatherJob?.cancel()
                weather = ""
                weatherAt = 0L
            }
        }
        // System services and the file system: off the main thread, which draws every second.
        val (status, charging) =
            withContext(Dispatchers.Default) { deviceStatus.statusValues() to deviceStatus.charging() }
        return status + mapOf(
            "charging" to if (charging) context.getString(TextR.string.status_charging) else "",
            "device" to snapshot[Settings.deviceName],
            "weather" to weather,
            "weatherAvailable" to (!weatherFailed && weather.isNotBlank()).toString(),
            "weatherError" to if (weatherFailed) weather else "",
            "weatherLoading" to (weatherJob?.isActive == true).toString(),
        )
    }

    /** Rows of [format], redrawn every second when it shows seconds, else every 10 seconds. */
    fun rows(format: String): Flow<List<StatusRow>> =
        if (format.isBlank()) flowOf(emptyList())
        else flow {
            while (true) {
                val now = ZonedDateTime.now()
                val values =
                    try {
                        values(format, settings.snapshot())
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        null
                    }
                if (values != null) emit(StatusLines.rows(format, values, now, Locale.getDefault()))
                val millis = System.currentTimeMillis()
                delay(
                    if (StatusLines.showsSeconds(format)) 1000 - millis % 1000
                    else minOf(10_000L, 60_000 - millis % 60_000)
                )
            }
        }
}
