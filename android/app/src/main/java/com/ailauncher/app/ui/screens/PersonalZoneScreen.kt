package com.ailauncher.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.home.SHORT_SCREEN_DP
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.lock.CodeCheck
import com.ailauncher.app.ui.lock.CodeField
import com.ailauncher.app.ui.lock.NoPhoneLockWarning
import com.ailauncher.app.ui.lock.rememberCodeEntry
import com.ailauncher.app.ui.sideInsets

@Composable
fun PersonalZoneScreen(viewModel: LauncherViewModel) {
    val security by viewModel.security.collectAsState()
    val privateApps by viewModel.personalZoneApps.collectAsState()
    val context = LocalContext.current
    val locks = viewModel.appLockManager
    val prompter = context.findLauncherActivity()?.prompter

    // Open until the screen goes off, not for as long as the page happens to stay in memory.
    val relocks by locks.relocks.collectAsState()
    var isUnlocked by remember(relocks) { mutableStateOf(false) }
    var choosingPin by remember { mutableStateOf(false) }
    var warnNoPhoneLock by remember { mutableStateOf(false) }

    val hasPin = security.methodOf(LockScope.PERSONAL_ZONE) != LockMethod.NONE
    val pinLost = security.isCodeLost(LockScope.PERSONAL_ZONE)

    if (warnNoPhoneLock) {
        NoPhoneLockWarning(onDismiss = { warnNoPhoneLock = false }) {
            warnNoPhoneLock = false
            choosingPin = true
        }
    }
    if (choosingPin) {
        PinDialog(onDismiss = { choosingPin = false }) { pin ->
            prompter?.beforeChange(LockScope.PERSONAL_ZONE) {
                isUnlocked = true
                locks.setPersonalZonePin(pin)
                choosingPin = false
            }
        }
    }

    if (!isUnlocked && hasPin) {
        val check =
            remember(locks) {
                CodeCheck({ locks.verify(LockScope.PERSONAL_ZONE, it) }, { locks.lockoutRemainingMs(LockScope.PERSONAL_ZONE) })
            }
        val entry = rememberCodeEntry(check) { isUnlocked = true }
        // Lock screen
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(sideInsets())
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.personal_zone_title),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                stringResource(if (pinLost) R.string.personal_zone_pin_lost else R.string.personal_zone_enter_pin),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            if (!pinLost) {
                CodeField(entry, LockMethod.PIN, Modifier.width(240.dp))
                Spacer(Modifier.height(16.dp))
                Button(onClick = { entry.submit() }, enabled = entry.canSubmit, shape = RoundedCornerShape(16.dp)) {
                    Text(stringResource(R.string.action_enter))
                }
            }
            if (prompter != null && (pinLost || prompter.hasPhoneLock)) {
                TextButton(
                    onClick = { prompter.askPhoneLock(LockScope.PERSONAL_ZONE, R.string.personal_zone_title) { isUnlocked = true } },
                ) {
                    Text(stringResource(R.string.lock_use_phone_lock))
                }
            }
        }
    } else {
        // Unlocked — show private apps
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(sideInsets())
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.personal_zone_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.weight(1f))
                if (hasPin) {
                    IconButton(onClick = { isUnlocked = false }) {
                        Icon(Icons.Rounded.Lock, stringResource(R.string.action_lock), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    val setPin = { if (prompter?.hasPhoneLock == true) choosingPin = true else warnNoPhoneLock = true }
                    TextButton(onClick = setPin) { Text(stringResource(R.string.dialog_set_pin)) }
                }
            }
            Spacer(Modifier.height(16.dp))

            ZoneApps(privateApps) { QuickItemsCard(Modifier.fillMaxWidth()) }
        }
    }
}

/** v20: [apps] is null until the first list of the phone's apps is there; "no apps" would not be true before that. */
@Composable
internal fun ColumnScope.ZoneApps(
    apps: List<AppInfo>?,
    card: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    // On a phone held sideways the card leaves no room under it, so it scrolls with the apps.
    val short = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP
    if (!short) {
        card()
        Spacer(Modifier.height(16.dp))
    }
    if (!short && apps.isNullOrEmpty()) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { NoZoneApps(loading = apps == null) }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).testTag("zone_apps"),
        ) {
            if (short) {
                item(span = { GridItemSpan(maxLineSpan) }) { card() }
                if (apps.isNullOrEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(contentAlignment = Alignment.Center) { NoZoneApps(loading = apps == null) }
                    }
                }
            }
            items(apps.orEmpty()) { app ->
                val bitmap =
                    com.ailauncher.app.ui.LocalIconCache.current
                        .getOrLoad(app.iconKey) { app.icon }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { launchApp(context, app.packageName) }.padding(4.dp),
                ) {
                    if (bitmap !=
                        null
                    ) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = app.label,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        app.label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(72.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoZoneApps(loading: Boolean) {
    if (loading) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            Icons.Rounded.FolderOff,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.personal_zone_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.personal_zone_add_hint),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}
