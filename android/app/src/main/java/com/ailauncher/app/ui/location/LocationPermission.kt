package com.ailauncher.app.ui.location

import android.Manifest
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.data.location.CoarseLocation
import com.ailauncher.app.ui.permission.PermissionState
import com.ailauncher.app.ui.permission.rememberPermission

/**
 * Approximate location (ACCESS_COARSE_LOCATION — never FINE), asked for in
 * context. Weather and the Jewish-calendar times use the default city until it's
 * granted ([CoarseLocation]), so the app only asks when the user does something
 * that needs it: the onboarding step, switching on Shabbat times or Shabbat
 * mode, or a "Use my location" button.
 */
@Composable
fun rememberLocationPermission(): PermissionState =
    rememberPermission(Manifest.permission.ACCESS_COARSE_LOCATION, prefsName = "location_permission")

/** While location isn't granted: says the default city is in use, with a button to change that. */
@Composable
fun DefaultCityNote(
    permission: PermissionState,
    modifier: Modifier = Modifier,
) {
    if (permission.granted) return
    Column(modifier) {
        Text(stringResource(R.string.location_default_city), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = permission::request) {
            Text(stringResource(if (permission.blocked) R.string.location_allow_in_settings else R.string.location_allow))
        }
    }
}
