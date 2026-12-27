package ru.kodnovorossii.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Android LocationManager: GNSS/GPS works offline; network provider is optional. No server, API key or GMS. */
object Geo {
    private const val MAX_CACHE_AGE_MS = 10 * 60 * 1000L
    fun finePermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasPermission(ctx: Context) = finePermission(ctx) ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun manager(ctx: Context) = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    fun isEnabled(ctx: Context): Boolean {
        val lm = manager(ctx) ?: return false
        return runCatching { lm.getProviders(true).any { it != LocationManager.PASSIVE_PROVIDER } }.getOrDefault(false)
    }

    private fun ageMs(location: Location): Long {
        val elapsed = location.elapsedRealtimeNanos
        return if (elapsed > 0) ((SystemClock.elapsedRealtimeNanos() - elapsed) / 1_000_000L).coerceAtLeast(0)
            else (System.currentTimeMillis() - location.time).coerceAtLeast(0)
    }
    fun isCached(location: Location) = ageMs(location) > 30_000L

    private fun usable(location: Location) = location.latitude.isFinite() && location.longitude.isFinite() &&
        location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0 &&
        ageMs(location) <= MAX_CACHE_AGE_MS

    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Location? {
        if (!hasPermission(ctx) || !isEnabled(ctx)) return null
        val lm = manager(ctx) ?: return null
        return runCatching { lm.getProviders(true) }.getOrDefault(emptyList()).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()?.takeIf(::usable)
        }.maxByOrNull { it.elapsedRealtimeNanos }
    }

    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context, timeoutMs: Long = 45_000): Location? {
        if (!hasPermission(ctx) || !isEnabled(ctx)) return null
        val lm = manager(ctx) ?: return null
        val precise = finePermission(ctx)
        // Do not request GPS with only approximate permission, which previously could throw SecurityException.
        val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
            .filter { it != LocationManager.PASSIVE_PROVIDER && (precise || it != LocationManager.GPS_PROVIDER) }
            .sortedBy { if (it == LocationManager.GPS_PROVIDER) 0 else 1 }
        if (providers.isEmpty()) return lastKnown(ctx)
        val fresh = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (usable(location) && cont.isActive) {
                            runCatching { lm.removeUpdates(this) }
                            cont.resume(location)
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
                var registered = false
                for (provider in providers) {
                    if (!cont.isActive) break
                    if (runCatching {
                        lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                    }.isSuccess) registered = true
                }
                if (!registered && cont.isActive) cont.resume(null)
                if (!cont.isActive) runCatching { lm.removeUpdates(listener) }
            }
        }
        // Location providers may have been disabled while waiting.
        return if (isEnabled(ctx) && hasPermission(ctx)) fresh ?: lastKnown(ctx) else null
    }
}
