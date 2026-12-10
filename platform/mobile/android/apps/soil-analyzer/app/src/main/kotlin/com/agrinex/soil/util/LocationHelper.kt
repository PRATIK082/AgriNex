package com.agrinex.soil.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat

/**
 * Reads the last known fix only when the operator explicitly asks for it.
 * There is no background location access and no fused provider dependency.
 */
object LocationHelper {
    data class Fix(val lat: Double, val lon: Double, val accuracyM: Double?)

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Fix? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val locations = mutableListOf<Location>()
        listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).forEach { provider ->
            runCatching {
                if (manager.isProviderEnabled(provider)) {
                    manager.getLastKnownLocation(provider)?.let { locations += it }
                }
            }
        }
        val best = locations.maxByOrNull { it.time } ?: return null
        return Fix(
            lat = best.latitude,
            lon = best.longitude,
            accuracyM = if (best.hasAccuracy()) best.accuracy.toDouble() else null,
        )
    }
}
