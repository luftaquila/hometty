package io.luftaquila.hometty.platform

import android.Manifest
import android.content.*
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.*
import androidx.core.location.LocationListenerCompat
import io.luftaquila.hometty.resources.R as TextR
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine

/** Where the device is, and the names of the place. */
class LocationAccess(private val context: Context, private val device: DeviceAccess) {
    suspend fun location(): String =
        coordinates().let {
            "latitude: ${it.latitude}\nlongitude: ${it.longitude}\naccuracy: ±${it.accuracy.toInt()} m"
        }

    /** Where the device is: a fix within 5 s, else the latest; [ask] false never prompts. */
    suspend fun coordinates(ask: Boolean = true): Location {
        val allowed =
            if (ask) device.permission(Manifest.permission.ACCESS_COARSE_LOCATION)
            else device.granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (!allowed) error(context.getString(TextR.string.message_no_location_permission))
        val manager = context.getSystemService(LocationManager::class.java)
        // Not the passive provider: it never makes a fix of its own.
        val enabled = manager.getProviders(true)
        val provider =
            // "fused": LocationManager.FUSED_PROVIDER, named only from API 31.
            listOf(LocationManager.NETWORK_PROVIDER, "fused", LocationManager.GPS_PROVIDER)
                .firstOrNull { it in enabled }
                ?: error(context.getString(TextR.string.message_location_is_disabled))
        // withTimeoutOrNull: a timeout must fail with a message, not end the command silently.
        val location =
            kotlinx.coroutines.withTimeoutOrNull(5000) {
                suspendCancellableCoroutine<Location> { continuation ->
                    val listener =
                        // Compat: Android 10 has no defaults for the other listener methods.
                        object : LocationListenerCompat {
                            override fun onLocationChanged(location: Location) {
                                manager.removeUpdates(this)
                                if (continuation.isActive) continuation.resume(location)
                            }

                            override fun onProviderDisabled(provider: String) {
                                manager.removeUpdates(this)
                                if (continuation.isActive)
                                    continuation.resumeWithException(
                                        IllegalStateException(context.getString(TextR.string.message_location_is_disabled))
                                    )
                            }
                        }
                    try {
                        manager.requestLocationUpdates(
                            provider,
                            0L,
                            0f,
                            listener,
                            Looper.getMainLooper(),
                        )
                    } catch (error: SecurityException) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                }
            } ?: latestKnown(manager) ?: error(context.getString(TextR.string.message_location_timeout))
        return location
    }

    /** The newest fix any provider kept, however old; null when none has one. */
    private fun latestKnown(manager: LocationManager): Location? =
        manager
            .getProviders(false)
            .mapNotNull {
                try {
                    manager.getLastKnownLocation(it)
                } catch (_: SecurityException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            .maxByOrNull { it.elapsedRealtimeNanos }

    /** The city and district at [location]; null when unknown within 5 seconds. */
    suspend fun place(location: Location): Place? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context)
        val addresses =
            kotlinx.coroutines.withTimeoutOrNull(5000) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    suspendCancellableCoroutine { continuation ->
                        geocoder.getFromLocation(
                            location.latitude,
                            location.longitude,
                            5,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (continuation.isActive) continuation.resume(addresses.toList())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (continuation.isActive) continuation.resume(emptyList())
                                }
                            },
                        )
                    }
                else
                    // Blocking call: run apart, withContext would wait past the timeout.
                    CoroutineScope(Dispatchers.IO)
                        .async {
                            try {
                                @Suppress("DEPRECATION")
                                geocoder.getFromLocation(location.latitude, location.longitude, 5).orEmpty()
                            } catch (_: IOException) {
                                emptyList()
                            }
                        }
                        .await()
            }
        if (addresses.isNullOrEmpty()) return null
        fun first(part: (Address) -> String?) =
            addresses.firstNotNullOfOrNull { part(it)?.takeIf(String::isNotBlank) }.orEmpty()
        return Place(
            // A metropolitan city has no locality: use the province-level area.
            city = first { it.locality }.ifEmpty { first { it.adminArea } },
            district = first { it.subLocality },
        )
    }
}

/** Names for where the device is; a part Android does not know is empty. */
data class Place(val city: String, val district: String)
