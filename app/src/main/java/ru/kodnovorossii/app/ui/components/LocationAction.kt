package ru.kodnovorossii.app.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import ru.kodnovorossii.app.AppViewModel
import ru.kodnovorossii.app.data.Geo

/** Ask for permission only when the user requests location, and retry after granting it. */
@Composable
fun rememberLocationAction(vm: AppViewModel, beforeRequest: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val currentBefore = rememberUpdatedState(beforeRequest)
    fun locate() {
        currentBefore.value()
        if (!Geo.isEnabled(context)) {
            vm.refreshLocation()
            runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        } else vm.refreshLocation()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it } || Geo.hasPermission(context)) locate()
        else vm.refreshLocation()
    }
    return {
        if (Geo.hasPermission(context)) locate()
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}

@Composable
fun rememberLocationSettingsAction(): () -> Unit {
    val context = LocalContext.current
    return {
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"))) }
        Unit
    }
}
