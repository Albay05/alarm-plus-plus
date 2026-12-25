package com.albay.alarm.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/** Anlık konumu bir kez alır. İzin yoksa ya da konum alınamazsa [onResult] null ile çağrılır. */
@SuppressLint("MissingPermission")
fun fetchCurrentLocation(context: Context, onResult: (Pair<Double, Double>?) -> Unit) {
    if (!hasLocationPermission(context)) return onResult(null)
    LocationServices.getFusedLocationProviderClient(context)
        .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
        .addOnSuccessListener { loc -> onResult(loc?.let { it.latitude to it.longitude }) }
        .addOnFailureListener { onResult(null) }
}
