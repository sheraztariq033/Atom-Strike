package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SettingsOverlay(
    sfxEnabled: Boolean,
    sfxVolume: Float,
    hapticsEnabled: Boolean,
    reducedFlashAndShake: Boolean,
    reducedMotionEnabled: Boolean,
    systemReducedMotion: Boolean,
    graphicsSafeMode: Boolean,
    storageSynced: Boolean = true,
    versionName: String = BuildConfig.VERSION_NAME,
    versionCode: Int = BuildConfig.VERSION_CODE,
    onToggleSfx: () -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onSfxVolumeChangeFinished: (Float) -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedFlashAndShake: () -> Unit,
    onToggleReducedMotion: () -> Unit,
    onToggleGraphicsSafeMode: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onReplayTraining: () -> Unit,
    onClose: () -> Unit,
) {
    val expandedFontScale = isExpandedFontScale()
    var sliderVolume by remember(sfxVolume) { mutableFloatStateOf(sfxVolume.coerceIn(0f, 1f)) }
    var diagnosticsCopied by remember { mutableStateOf(false) }

    LaunchedEffect(diagnosticsCopied) {
        if (diagnosticsCopied) {
            delay(1500L)
            diagnosticsCopied = false
        }
    }

    val amberSwitchColors =
        SwitchDefaults.colors(
            checkedThumbColor = HudTextPrimary,
            checkedTrackColor = OrdnanceAmber,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = HudTextSecondary,
            uncheckedTrackColor = CarbonSurface,
            uncheckedBorderColor = CarbonBorder,
            disabledCheckedThumbColor = HudTextPrimary,
            disabledCheckedTrackColor = OrdnanceAmber.copy(alpha = 0.65f),
            disabledCheckedBorderColor = Color.Transparent,
        )

    val cyanSwitchColors =
        SwitchDefaults.colors(
            checkedThumbColor = HudTextPrimary,
            checkedTrackColor = AegisCyan,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = HudTextSecondary,
            uncheckedTrackColor = CarbonSurface,
            uncheckedBorderColor = CarbonBorder,
            disabledCheckedThumbColor = HudTextPrimary,
            disabledCheckedTrackColor = AegisCyan.copy(alpha = 0.65f),
            disabledCheckedBorderColor = Color.Transparent,
        )

    val syncStatusText =
        stringResource(
            if (storageSynced) {
                R.string.settings_storage_synced
            } else {
                R.string.settings_storage_offline
            },
        )

    TacticalModalDialog(
        paneTitle = stringResource(R.string.modal_pane_settings),
        onDismissRequest = onClose,
        style = TacticalModalStyle.CENTERED,
        dismissOnBackPress = true,
        dismissOnClickOutside = true,
        scrimColor = ObsidianBackdrop.copy(alpha = 0.80f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        testTag = "settings_modal",
    ) {
        Surface(
            modifier =
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(0.94f)
                    .consumeModalBackdropPointers()
                    .testTag("settings_panel"),
            color = CarbonSurface.copy(alpha = 0.98f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, CarbonBorder),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(CarbonElevated)
                            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = OrdnanceAmber,
                            modifier = Modifier.size(20.dp),
                        )
                        OverlayHeading(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrdnanceAmber,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier =
                            Modifier
                                .size(48.dp)
                                .testTag("settings_header_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.settings_close_cd),
                            tint = HudTextSecondary,
                        )
                    }
                }

                HorizontalDivider(color = CarbonBorder.copy(alpha = 0.65f))

                // Scrollable Body
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // AUDIO SECTION
                    SettingsSection(
                        title = stringResource(R.string.settings_section_audio),
                    ) {
                        TacticalSwitchRow(
                            label = stringResource(R.string.sfx_label),
                            checked = sfxEnabled,
                            onCheckedChange = onToggleSfx,
                            colors = amberSwitchColors,
                            testTag = "settings_sfx_switch",
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTargetDp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        )

                        HorizontalDivider(color = CarbonBorder.copy(alpha = 0.55f))

                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.sfx_volume_label),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = HudTextPrimary,
                                )
                                Text(
                                    text = "${(sliderVolume * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OrdnanceAmber,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("settings_sfx_volume_percent"),
                                )
                            }
                            Slider(
                                value = sliderVolume,
                                onValueChange = { next ->
                                    val clamped = next.coerceIn(0f, 1f)
                                    sliderVolume = clamped
                                    onSfxVolumeChange(clamped)
                                },
                                onValueChangeFinished = {
                                    onSfxVolumeChangeFinished(sliderVolume)
                                },
                                valueRange = 0f..1f,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_sfx_volume_slider"),
                                colors =
                                    SliderDefaults.colors(
                                        thumbColor = HudTextPrimary,
                                        activeTrackColor = OrdnanceAmber,
                                        inactiveTrackColor = CarbonBorder.copy(alpha = 0.6f),
                                    ),
                            )
                        }

                        HorizontalDivider(color = CarbonBorder.copy(alpha = 0.55f))

                        TacticalSwitchRow(
                            label = stringResource(R.string.haptics_label),
                            checked = hapticsEnabled,
                            onCheckedChange = onToggleHaptics,
                            colors = cyanSwitchColors,
                            testTag = "settings_haptics_switch",
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTargetDp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }

                    // ACCESSIBILITY SECTION
                    SettingsSection(
                        title = stringResource(R.string.settings_section_accessibility),
                    ) {
                        TacticalSwitchRow(
                            label = stringResource(R.string.reduced_flash_shake_label),
                            checked = reducedFlashAndShake,
                            onCheckedChange = onToggleReducedFlashAndShake,
                            colors = cyanSwitchColors,
                            testTag = "settings_reduced_flash_switch",
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTargetDp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        )

                        HorizontalDivider(color = CarbonBorder.copy(alpha = 0.55f))

                        TacticalSwitchRow(
                            label = stringResource(R.string.reduced_motion_label),
                            subtitle =
                                stringResource(
                                    if (systemReducedMotion) {
                                        R.string.reduced_motion_system_active
                                    } else {
                                        R.string.reduced_motion_subtitle
                                    },
                                ),
                            checked = reducedMotionEnabled,
                            enabled = !systemReducedMotion,
                            onCheckedChange = onToggleReducedMotion,
                            colors = cyanSwitchColors,
                            testTag = "settings_reduced_motion_switch",
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTargetDp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }

                    // SUPPORT & SYSTEM SECTION
                    SettingsSection(
                        title = stringResource(R.string.settings_section_support_system),
                    ) {
                        TacticalSwitchRow(
                            label = stringResource(R.string.settings_graphics_safe_mode_label),
                            subtitle = stringResource(R.string.settings_graphics_safe_mode_subtitle),
                            checked = graphicsSafeMode,
                            onCheckedChange = onToggleGraphicsSafeMode,
                            colors = amberSwitchColors,
                            testTag = "settings_graphics_safe_mode_switch",
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTargetDp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        )

                        HorizontalDivider(color = CarbonBorder.copy(alpha = 0.55f))

                        val copyLabel =
                            stringResource(
                                if (diagnosticsCopied) {
                                    R.string.settings_diagnostics_copied
                                } else {
                                    R.string.settings_copy_diagnostics
                                },
                            )
                        val copyBorder = if (diagnosticsCopied) AegisCyan else CarbonBorder
                        val copyTextColor = if (diagnosticsCopied) AegisCyan else HudTextPrimary

                        if (expandedFontScale) {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ScalableOutlinedActionButton(
                                    text = copyLabel,
                                    onClick = {
                                        onCopyDiagnostics()
                                        diagnosticsCopied = true
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_copy_diagnostics_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, copyBorder),
                                    textStyle = MaterialTheme.typography.labelMedium,
                                    textColor = copyTextColor,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                )
                                ScalableOutlinedActionButton(
                                    text = stringResource(R.string.replay_training),
                                    onClick = onReplayTraining,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_replay_training_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, CarbonBorder),
                                    textStyle = MaterialTheme.typography.labelMedium,
                                    textColor = HudTextPrimary,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                )
                            }
                        } else {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ScalableOutlinedActionButton(
                                    text = copyLabel,
                                    onClick = {
                                        onCopyDiagnostics()
                                        diagnosticsCopied = true
                                    },
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .testTag("settings_copy_diagnostics_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, copyBorder),
                                    textStyle = MaterialTheme.typography.labelSmall,
                                    textColor = copyTextColor,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                )
                                ScalableOutlinedActionButton(
                                    text = stringResource(R.string.replay_training),
                                    onClick = onReplayTraining,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .testTag("settings_replay_training_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, CarbonBorder),
                                    textStyle = MaterialTheme.typography.labelSmall,
                                    textColor = HudTextPrimary,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = CarbonBorder.copy(alpha = 0.55f))

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text =
                                    stringResource(
                                        R.string.settings_version_status_format,
                                        versionName,
                                        versionCode,
                                        syncStatusText,
                                    ),
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("settings_version_info"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = CarbonBorder.copy(alpha = 0.65f))

                // Sticky Footer
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(CarbonElevated)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    ScalablePrimaryButton(
                        text = stringResource(R.string.close),
                        onClick = onClose,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag("settings_close_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = OrdnanceAmber,
                                contentColor = ObsidianBackdrop,
                            ),
                        textStyle = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = OrdnanceAmber,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = CarbonElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, CarbonBorder.copy(alpha = 0.7f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}
