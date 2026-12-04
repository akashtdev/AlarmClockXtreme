package com.sysadmindoc.alarmclock.ui.alarmedit

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sysadmindoc.alarmclock.R
import com.sysadmindoc.alarmclock.blocking.AppBlockController
import com.sysadmindoc.alarmclock.blocking.AppBlockPolicy
import com.sysadmindoc.alarmclock.blocking.AppBlockStore
import com.sysadmindoc.alarmclock.ui.components.AppFilterChip
import com.sysadmindoc.alarmclock.ui.components.AppInputShape
import com.sysadmindoc.alarmclock.ui.components.AppStatusChip
import com.sysadmindoc.alarmclock.ui.components.AppTextButton
import com.sysadmindoc.alarmclock.ui.components.appOutlinedTextFieldColors
import com.sysadmindoc.alarmclock.ui.components.appSwitchColors
import com.sysadmindoc.alarmclock.ui.theme.DismissGreen
import com.sysadmindoc.alarmclock.ui.theme.SurfaceMedium
import com.sysadmindoc.alarmclock.ui.theme.TextMuted
import com.sysadmindoc.alarmclock.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class BlockableApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?
)

/** Apps that show up in the launcher, less the ones a block may never touch. */
internal fun loadBlockableApps(context: Context): List<BlockableApp> {
    val pm = context.packageManager
    val never = AppBlockPolicy.neverBlock(context)
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcherIntent, 0)
        .map { it.activityInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName !in never }
        .map { info ->
            BlockableApp(
                packageName = info.packageName,
                label = info.loadLabel(pm).toString(),
                icon = runCatching { info.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            )
        }
        .sortedBy { it.label.lowercase() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppBlockSectionContent(
    state: AlarmEditUiState,
    viewModel: AlarmEditViewModel
) {
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }
    var showDisclosure by remember { mutableStateOf(false) }

    // Re-read the permission switches when the user comes back from Settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val accessibilityOn = remember(resumeTick) { AppBlockController.isAccessibilityEnabled(context) }
    val adminOn = remember(resumeTick) { AppBlockController.isDeviceAdminActive(context) }
    val running = remember(resumeTick) { AppBlockStore.active(context) }

    SettingsRow(label = stringResource(R.string.alarm_edit_app_block_toggle)) {
        Switch(
            checked = state.appBlockEnabled,
            onCheckedChange = viewModel::updateAppBlockEnabled,
            colors = appSwitchColors()
        )
    }

    if (state.appBlockEnabled) {
        val selectedLabels = remember(state.appBlockPackages) {
            state.appBlockPackages.map { pkg ->
                runCatching {
                    context.packageManager.getApplicationLabel(
                        context.packageManager.getApplicationInfo(pkg, 0)
                    ).toString()
                }.getOrDefault(pkg)
            }.sortedBy { it.lowercase() }
        }
        SettingsRow(label = stringResource(R.string.alarm_edit_app_block_apps)) {
            SettingsValueButton(
                label = if (state.appBlockPackages.isEmpty()) {
                    stringResource(R.string.alarm_edit_app_block_choose)
                } else {
                    pluralStringResource(
                        R.plurals.alarm_edit_app_block_app_count,
                        state.appBlockPackages.size,
                        state.appBlockPackages.size
                    )
                },
                onClick = { showPicker = true }
            )
        }
        if (selectedLabels.isNotEmpty()) {
            Text(
                text = selectedLabels.joinToString(", "),
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = stringResource(R.string.alarm_edit_app_block_duration),
            color = TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 4.dp)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppBlockStore.DURATION_OPTIONS.forEach { minutes ->
                AppFilterChip(
                    label = if (minutes % 60 == 0) {
                        pluralStringResource(R.plurals.alarmlist_hours, minutes / 60, minutes / 60)
                    } else {
                        stringResource(R.string.alarmlist_min, minutes)
                    },
                    selected = state.appBlockMinutes == minutes,
                    onClick = { viewModel.updateAppBlockMinutes(minutes) }
                )
            }
        }

        SettingsRow(label = stringResource(R.string.alarm_edit_app_block_permission)) {
            if (accessibilityOn) {
                AppStatusChip(label = stringResource(R.string.alarm_edit_app_block_on), color = DismissGreen)
            } else {
                AppTextButton(onClick = { showDisclosure = true }) {
                    Text(stringResource(R.string.alarm_edit_app_block_turn_on))
                }
            }
        }
        SettingsRow(label = stringResource(R.string.alarm_edit_app_block_uninstall)) {
            if (adminOn) {
                AppStatusChip(label = stringResource(R.string.alarm_edit_app_block_on), color = DismissGreen)
            } else {
                AppTextButton(onClick = { requestDeviceAdmin(context) }) {
                    Text(stringResource(R.string.alarm_edit_app_block_turn_on))
                }
            }
        }

        running?.let { block ->
            val minutesLeft = ((block.remainingMillis + 59_999L) / 60_000L).toInt()
            SettingsHint(
                pluralStringResource(R.plurals.alarm_edit_app_block_running, minutesLeft, minutesLeft),
                tone = HintTone.Neutral
            )
        }
        if (!accessibilityOn) {
            SettingsHint(
                stringResource(R.string.alarm_edit_app_block_needs_permission),
                tone = HintTone.Warning
            )
        }
        if ((!accessibilityOn || !adminOn) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ blocks Accessibility (and on newer versions device
            // admin) for apps installed outside an app store until the user
            // allows "restricted settings" for this app in App info.
            SettingsHint(
                stringResource(R.string.alarm_edit_app_block_restricted_hint),
                tone = HintTone.Neutral
            )
            AppTextButton(onClick = { openAppInfo(context) }) {
                Text(stringResource(R.string.alarm_edit_app_block_open_app_info))
            }
        }
        SettingsHint(
            stringResource(R.string.alarm_edit_app_block_rules_hint),
            tone = HintTone.Neutral
        )
    }

    if (showDisclosure) {
        // Play's prominent-disclosure rule: say what the service reads before
        // sending anyone to switch it on.
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            title = { Text(stringResource(R.string.alarm_edit_app_block_disclosure_title)) },
            text = { Text(stringResource(R.string.alarm_edit_app_block_disclosure_body)) },
            confirmButton = {
                AppTextButton(onClick = {
                    showDisclosure = false
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) {
                    Text(stringResource(R.string.alarm_edit_app_block_disclosure_continue))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { showDisclosure = false }) {
                    Text(stringResource(R.string.alarm_edit_app_block_not_now))
                }
            }
        )
    }

    if (showPicker) {
        AppBlockPickerSheet(
            initiallySelected = state.appBlockPackages,
            onDone = { picked ->
                viewModel.updateAppBlockPackages(picked)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

private fun openAppInfo(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun requestDeviceAdmin(context: Context) {
    runCatching {
        context.startActivity(
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AppBlockController.adminComponent(context))
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    context.getString(R.string.app_block_admin_explanation)
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppBlockPickerSheet(
    initiallySelected: Set<String>,
    onDone: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf(initiallySelected) }
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<BlockableApp>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { loadBlockableApps(context) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceMedium,
        dragHandle = { com.sysadmindoc.alarmclock.ui.components.AppSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.alarm_edit_app_block_picker_title),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                AppTextButton(onClick = { onDone(selected) }) {
                    Text(
                        stringResource(R.string.alarm_edit_app_block_done),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.alarm_edit_app_block_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
                colors = appOutlinedTextFieldColors(),
                shape = AppInputShape,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            val list = apps
            if (list == null) {
                Text(
                    text = stringResource(R.string.alarm_edit_app_block_loading),
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                val shown = if (query.isBlank()) list else list.filter {
                    it.label.contains(query.trim(), ignoreCase = true)
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        val checked = app.packageName in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Checkbox) {
                                    selected = if (checked) selected - app.packageName else selected + app.packageName
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val icon = app.icon
                            if (icon != null) {
                                Image(
                                    bitmap = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
                                )
                            } else {
                                Box(modifier = Modifier.size(36.dp))
                            }
                            Text(
                                text = app.label,
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                    checkmarkColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}
