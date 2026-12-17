package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CareerProfile
import com.example.data.SiloSkin
import com.example.monetization.CloudSyncStatus
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.HeroOfferConfig
import com.example.monetization.MonetizationUiState
import com.example.monetization.ShopOfferItem
import com.example.monetization.ShopPurchaseCurrency
import com.example.monetization.ShopTab
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import com.example.ui.theme.WarmCarbonBorder
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

internal val ShopModalSurface = Color(0xFF161C26)
internal val ShopHeroSurface = Color(0xFF1A202A)
private val ShopEntitlementBarSurface = Color(0xFF181C25)
internal val ShopCardSurface = Color(0xFF242A35)
private val ShopAmberPrimary = Color(0xFFFFC174)
private val ShopAmberCta = Color(0xFFF59E0B)
private val ShopOnAmber = Color(0xFF2A1700)
private val ShopCyanCta = Color(0xFF03B5D3)
private val ShopOnCyan = Color(0xFF003640)

/**
 * Remote-Config-driven landscape Live Supply Shop modal matching the approved Stitch design:
 * cloud-synced pilot status pill, timed Vanguard Commander Bundle hero strip, and 3-tab
 * server-verified catalog (Bundles, Atom Cores, Silo Skins).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopOverlay(
    state: MonetizationUiState,
    profile: CareerProfile,
    onSignInOrSync: () -> Unit,
    onRestorePurchases: () -> Unit = {},
    onPurchaseProduct: (String) -> Unit,
    onEquipSkin: (SiloSkin) -> Unit,
    onDismissStatus: () -> Unit,
    onClose: () -> Unit,
    nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
    onRetryAction: () -> Unit = {},
) {
    var activeTab by remember { mutableStateOf(ShopTab.BUNDLES) }
    val fmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val isPortrait = isPortraitLayout()
    val expandedFontScale = isExpandedFontScale()
    val compactVerticalLayout = isPortrait || expandedFontScale

    val heroOwned =
        state.removeAdsOwned &&
            (
                state.catalog.heroOffer.skinIdGranted == null ||
                    state.catalog.heroOffer.skinIdGranted in state.ownedSkins
            )

    val tabItems =
        remember(state.catalog, activeTab) {
            state.catalog.items.filter { it.tab == activeTab }
        }

    TacticalModalDialog(
        paneTitle = stringResource(R.string.modal_pane_shop),
        onDismissRequest = onClose,
        style = TacticalModalStyle.CENTERED,
        dismissOnBackPress = true,
        dismissOnClickOutside = true,
        scrimColor = ObsidianBackdrop.copy(alpha = 0.84f),
        contentPadding = PaddingValues(horizontal = if (isPortrait) 10.dp else 16.dp, vertical = 10.dp),
        testTag = "shop_overlay_root",
    ) {
        Surface(
            modifier =
                Modifier
                    .widthIn(max = 1040.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f),
            color = ShopModalSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, WarmCarbonBorder),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                ShopHeaderBar(
                    state = state,
                    formattedCores = fmt.format(state.atomCores),
                    isPortrait = isPortrait,
                    onSignInOrSync = onSignInOrSync,
                    onRestorePurchases = onRestorePurchases,
                    onClose = onClose,
                )

                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(WarmCarbonBorder),
                )

                if (state.isBusy) {
                    LinearProgressIndicator(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .testTag("shop_busy_progress_bar"),
                        color = AegisCyan,
                        trackColor = WarmCarbonBorder.copy(alpha = 0.35f),
                    )
                }

                val statusBanner: @Composable () -> Unit = {
                    state.shopFeedback?.let { feedback ->
                        val bannerAccent = if (feedback.isError) SignalCrimson else SupplyEmerald
                        val actionLabel =
                            when (feedback.recoveryAction) {
                                FeedbackRecoveryAction.RETRY -> stringResource(R.string.action_retry)
                                FeedbackRecoveryAction.SIGN_IN -> stringResource(R.string.action_sign_in)
                                FeedbackRecoveryAction.RESTORE -> stringResource(R.string.shop_restore)
                                FeedbackRecoveryAction.NONE -> null
                            }
                        val onBannerAction: () -> Unit =
                            when (feedback.recoveryAction) {
                                FeedbackRecoveryAction.RETRY -> onRetryAction
                                FeedbackRecoveryAction.SIGN_IN -> onSignInOrSync
                                FeedbackRecoveryAction.RESTORE -> onRestorePurchases
                                FeedbackRecoveryAction.NONE -> ({})
                            }
                        TacticalStatusBanner(
                            message = feedback.message,
                            isError = feedback.isError,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag("shop_status_banner"),
                            containerColor = bannerAccent.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.65f)),
                            shape = if (expandedFontScale) RoundedCornerShape(8.dp) else RoundedCornerShape(0.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                            leadingContent = {
                                Icon(
                                    imageVector = if (feedback.isError) Icons.Filled.Warning else Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = bannerAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingAction = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (actionLabel != null) {
                                        Button(
                                            onClick = onBannerAction,
                                            enabled = !state.isBusy,
                                            modifier =
                                                Modifier
                                                    .defaultMinSize(minHeight = 36.dp)
                                                    .testTag("shop_status_action_button"),
                                            shape = RoundedCornerShape(4.dp),
                                            colors =
                                                ButtonDefaults.buttonColors(
                                                    containerColor = ShopAmberCta,
                                                    contentColor = ShopOnAmber,
                                                ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = actionLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = onDismissStatus,
                                        modifier =
                                            Modifier
                                                .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                                                .testTag("shop_status_dismiss_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.dismiss_alert),
                                            tint = HudTextSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                // Inline Scoped Recovery / Status Banner pinned below header at standard scale
                if (!expandedFontScale) {
                    statusBanner()
                }

                // Scrollable Modal Body (ensures zero clipping on compact landscape viewports)
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = if (isPortrait) 12.dp else 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (expandedFontScale) {
                        statusBanner()
                    }
                    // Horizontal Timed-Offer Hero Strip
                    TimedHeroOfferStrip(
                        hero = state.catalog.heroOffer,
                        isOwned = heroOwned,
                        isBusy = state.isBusy,
                        isPortrait = isPortrait,
                        nowEpochMsProvider = nowEpochMsProvider,
                        onBuy = { onPurchaseProduct(state.catalog.heroOffer.productId) },
                    )

                    // Compact Horizontal Active Entitlements Bar
                    ActiveEntitlementsStrip(
                        bonusDraftRerolls = state.bonusDraftRerolls,
                        removeAdsOwned = state.removeAdsOwned,
                        ownedSkinsCount = state.ownedSkins.size,
                        isPortrait = isPortrait,
                    )

                    // 3-Tab Selector Row + Truthful Cloud Trust Indicator
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FlowRow(
                                modifier = Modifier.selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ShopTab.entries.forEach { tab ->
                                    val selected = tab == activeTab
                                    ScalableFilterChip(
                                        label = tab.label,
                                        selected = selected,
                                        accentColor = ShopAmberPrimary,
                                        onClick = { activeTab = tab },
                                        modifier = Modifier.testTag("shop_tab_${tab.name.lowercase()}"),
                                        shape = RoundedCornerShape(8.dp),
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 8.dp,
                                    )
                                }
                            }

                            ShopTrustIndicatorBadge(syncStatus = state.syncStatus)
                        }

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(WarmCarbonBorder),
                        )

                        // Storefront Card Grid (3 columns at standard scale, stacked vertically at expanded font scale)
                        val renderCatalogCard: @Composable (ShopOfferItem, Modifier) -> Unit = { item, cardModifier ->
                            val matchingSkin =
                                item.skinIdGranted?.let { skinName ->
                                    SiloSkin.entries.firstOrNull { it.name == skinName }
                                }
                            val isSkinUnlocked =
                                matchingSkin != null && (
                                    matchingSkin.name in state.ownedSkins ||
                                        matchingSkin.isUnlocked(
                                            profile.highestWave,
                                            profile.totalBossesDefeated,
                                            profile.totalKills,
                                        )
                                )
                            val isEquipped =
                                matchingSkin != null &&
                                    profile.selectedSkinName == matchingSkin.name
                            val isItemOwned =
                                when {
                                    item.grantsRemoveAds && state.removeAdsOwned -> true
                                    item.currency == ShopPurchaseCurrency.ATOM_CORES && matchingSkin != null && isSkinUnlocked -> true
                                    else -> false
                                }

                            ShopCatalogCard(
                                item = item,
                                isOwned = isItemOwned,
                                isEquipped = isEquipped,
                                isBusy = state.isBusy,
                                modifier = cardModifier,
                                onAction = {
                                    if (item.currency == ShopPurchaseCurrency.ATOM_CORES &&
                                        isSkinUnlocked &&
                                        matchingSkin != null
                                    ) {
                                        onEquipSkin(matchingSkin)
                                    } else {
                                        onPurchaseProduct(item.productId)
                                    }
                                },
                            )
                        }

                        if (compactVerticalLayout) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                tabItems.forEach { item ->
                                    renderCatalogCard(item, Modifier.fillMaxWidth())
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                tabItems.chunked(3).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        rowItems.forEach { item ->
                                            renderCatalogCard(item, Modifier.weight(1f))
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShopHeaderBar(
    state: MonetizationUiState,
    formattedCores: String,
    isPortrait: Boolean,
    onSignInOrSync: () -> Unit,
    onRestorePurchases: () -> Unit,
    onClose: () -> Unit,
) {
    val expandedFontScale = isExpandedFontScale()
    val stackedHeader = isPortrait || expandedFontScale
    val (pillLabel, pillColor, pillIcon) =
        when (state.syncStatus) {
            CloudSyncStatus.CLOUD_SYNCED -> {
                Triple(
                    "CLOUD SYNCED · ${state.pilotDisplayName.ifBlank { "PILOT ACCOUNT" }.uppercase(Locale.US)}",
                    SupplyEmerald,
                    Icons.Filled.CloudDone,
                )
            }

            CloudSyncStatus.SYNCING -> {
                Triple(
                    "SYNCING CLOUD...",
                    AegisCyan,
                    Icons.Filled.CloudSync,
                )
            }

            CloudSyncStatus.OFFLINE_CACHE -> {
                Triple(
                    stringResource(R.string.shop_trust_offline_cached),
                    OrdnanceAmber,
                    Icons.Filled.CloudOff,
                )
            }

            CloudSyncStatus.GUEST_LOCAL -> {
                Triple(
                    "${stringResource(R.string.shop_trust_local_guest)} · SIGN IN TO SYNC",
                    HudTextSecondary,
                    Icons.Filled.CloudSync,
                )
            }
        }

    val cloudSyncPill: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.testTag("shop_cloud_sync_pill"),
            color = pillColor.copy(alpha = 0.12f),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, pillColor),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = pillIcon,
                    contentDescription = null,
                    tint = pillColor,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = pillColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val atomCoresPill: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.testTag("shop_atom_cores_pill"),
            color = ObsidianBackdrop,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, WarmCarbonBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = null,
                    tint = ShopAmberPrimary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "$formattedCores ATOM CORES",
                    style = MaterialTheme.typography.labelMedium,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                )
            }
        }
    }

    val bonusRerollsPill: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.testTag("shop_bonus_rerolls_pill"),
            color = ObsidianBackdrop,
            shape = RoundedCornerShape(6.dp),
            border =
                BorderStroke(
                    1.dp,
                    if (state.bonusDraftRerolls > 0) ShopAmberCta.copy(alpha = 0.7f) else WarmCarbonBorder,
                ),
        ) {
            Text(
                text = stringResource(R.string.shop_rerolls_format, state.bonusDraftRerolls),
                style = MaterialTheme.typography.labelMedium,
                color = if (state.bonusDraftRerolls > 0) ShopAmberPrimary else HudTextSecondary,
                fontWeight = FontWeight.Bold,
                maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }

    val restoreButton: @Composable () -> Unit = {
        OutlinedButton(
            onClick = onRestorePurchases,
            enabled = !state.isBusy,
            modifier =
                Modifier
                    .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                    .testTag("shop_restore_button"),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, AegisCyan),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AegisCyan),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier =
                        Modifier
                            .size(13.dp)
                            .testTag("shop_restore_spinner"),
                    strokeWidth = 2.dp,
                    color = AegisCyan,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = stringResource(R.string.shop_restore),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
            )
        }
    }

    val signInSyncButton: @Composable () -> Unit = {
        OutlinedButton(
            onClick = onSignInOrSync,
            enabled = !state.isBusy,
            modifier =
                Modifier
                    .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                    .testTag("shop_sign_in_sync_button"),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, AegisCyan),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AegisCyan),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = AegisCyan,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = stringResource(R.string.shop_sign_in_sync),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
            )
        }
    }

    val closeButton: @Composable () -> Unit = {
        IconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                    .border(1.dp, WarmCarbonBorder, RoundedCornerShape(6.dp))
                    .testTag("shop_close_button"),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                tint = HudTextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }

    if (stackedHeader) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(ShopModalSurface)
                    .padding(horizontal = if (isPortrait) 12.dp else 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OverlayHeading(
                    text = stringResource(R.string.shop_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                closeButton()
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                cloudSyncPill()
                atomCoresPill()
                bonusRerollsPill()
                restoreButton()
                signInSyncButton()
            }
        }
    } else {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(ShopModalSurface)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Title & Cloud Synced Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                OverlayHeading(
                    text = stringResource(R.string.shop_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary,
                )
                cloudSyncPill()
            }

            // Right: Currency Readout, Rerolls Badge, Restore, Sign In / Sync, Close
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                atomCoresPill()
                bonusRerollsPill()
                restoreButton()
                signInSyncButton()
                closeButton()
            }
        }
    }
}

@Composable
private fun ShopTrustIndicatorBadge(syncStatus: CloudSyncStatus) {
    val (label, color, icon) =
        when (syncStatus) {
            CloudSyncStatus.CLOUD_SYNCED -> {
                Triple(
                    stringResource(R.string.shop_server_verified),
                    SupplyEmerald,
                    Icons.Filled.VerifiedUser,
                )
            }

            CloudSyncStatus.SYNCING -> {
                Triple(
                    stringResource(R.string.shop_trust_syncing),
                    AegisCyan,
                    Icons.Filled.CloudSync,
                )
            }

            CloudSyncStatus.OFFLINE_CACHE -> {
                Triple(
                    stringResource(R.string.shop_trust_offline_cached),
                    OrdnanceAmber,
                    Icons.Filled.CloudOff,
                )
            }

            CloudSyncStatus.GUEST_LOCAL -> {
                Triple(
                    stringResource(R.string.shop_trust_local_guest),
                    HudTextSecondary,
                    Icons.Filled.CloudOff,
                )
            }
        }

    Surface(
        modifier =
            Modifier
                .padding(bottom = 6.dp)
                .testTag("shop_trust_badge"),
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveEntitlementsStrip(
    bonusDraftRerolls: Int,
    removeAdsOwned: Boolean,
    ownedSkinsCount: Int,
    isPortrait: Boolean = false,
) {
    val rerollsItem: @Composable () -> Unit = {
        Row(
            modifier = Modifier.testTag("shop_entitlement_rerolls"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.shop_entitlement_rerolls_label),
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.shop_entitlement_rerolls_value, bonusDraftRerolls),
                style = MaterialTheme.typography.labelSmall,
                color = if (bonusDraftRerolls > 0) ShopAmberPrimary else HudTextMuted,
                fontWeight = FontWeight.Bold,
            )
        }
    }
    val removeAdsItem: @Composable () -> Unit = {
        Row(
            modifier = Modifier.testTag("shop_entitlement_remove_ads"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (removeAdsOwned) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = SupplyEmerald,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = stringResource(R.string.shop_entitlement_remove_ads_label),
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    stringResource(
                        if (removeAdsOwned) {
                            R.string.shop_entitlement_remove_ads_verified
                        } else {
                            R.string.shop_entitlement_remove_ads_inactive
                        },
                    ),
                style = MaterialTheme.typography.labelSmall,
                color = if (removeAdsOwned) SupplyEmerald else HudTextMuted,
                fontWeight = FontWeight.Bold,
            )
        }
    }
    val skinsItem: @Composable () -> Unit = {
        Row(
            modifier = Modifier.testTag("shop_entitlement_skins"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.shop_entitlement_skins_label),
                style = MaterialTheme.typography.labelSmall,
                color = HudTextSecondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.shop_entitlement_skins_value, ownedSkinsCount),
                style = MaterialTheme.typography.labelSmall,
                color = if (ownedSkinsCount > 0) AegisCyan else HudTextMuted,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("shop_active_entitlements_strip"),
        color = ShopEntitlementBarSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, WarmCarbonBorder.copy(alpha = 0.65f)),
    ) {
        if (isPortrait) {
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rerollsItem()
                removeAdsItem()
                skinsItem()
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                rerollsItem()

                Box(
                    modifier =
                        Modifier
                            .width(1.dp)
                            .height(14.dp)
                            .background(WarmCarbonBorder.copy(alpha = 0.55f)),
                )

                removeAdsItem()

                Box(
                    modifier =
                        Modifier
                            .width(1.dp)
                            .height(14.dp)
                            .background(WarmCarbonBorder.copy(alpha = 0.55f)),
                )

                skinsItem()
            }
        }
    }
}

internal fun formatHeroOfferCountdown(remainingMs: Long): String {
    val totalMinutes = remainingMs / 60_000L
    if (totalMinutes <= 0L) {
        return "LIMITED OFFER · <1M LEFT"
    }
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) {
        "LIMITED OFFER · ${hours}H ${minutes}M LEFT"
    } else {
        "LIMITED OFFER · ${minutes}M LEFT"
    }
}

@Composable
private fun TimedHeroOfferStrip(
    hero: HeroOfferConfig,
    isOwned: Boolean,
    isBusy: Boolean,
    isPortrait: Boolean = false,
    nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
    onBuy: () -> Unit,
) {
    var nowMs by remember(hero.expiresAtEpochMs) { mutableLongStateOf(nowEpochMsProvider()) }
    LaunchedEffect(hero.expiresAtEpochMs) {
        val expiresAt = hero.expiresAtEpochMs ?: return@LaunchedEffect
        while (nowMs < expiresAt) {
            delay(30_000L)
            nowMs = nowEpochMsProvider()
        }
    }
    val remainingMs = hero.expiresAtEpochMs?.let { it - nowMs }?.takeIf { it > 0L }
    val showLiveCountdown = remainingMs != null
    val resolvedBadgeText =
        if (remainingMs != null) {
            formatHeroOfferCountdown(remainingMs)
        } else {
            stringResource(R.string.shop_featured_bundle)
        }

    val expandedFontScale = isExpandedFontScale()
    val heroDetails: @Composable (Modifier) -> Unit = { detailsModifier ->
        Column(
            modifier = detailsModifier,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                modifier = Modifier.testTag("shop_hero_badge"),
                color = ShopAmberCta.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, ShopAmberPrimary),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (showLiveCountdown) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = ShopAmberPrimary,
                            modifier =
                                Modifier
                                    .size(12.dp)
                                    .testTag("shop_hero_countdown_icon"),
                        )
                    }
                    Text(
                        text = resolvedBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ShopAmberPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = hero.title,
                style = MaterialTheme.typography.headlineSmall,
                color = HudTextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = hero.description,
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextSecondary,
            )
        }
    }

    val heroActions: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isOwned && hero.originalPriceLabel.isNotBlank()) {
                Text(
                    text = hero.originalPriceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = HudTextMuted,
                    textDecoration = TextDecoration.LineThrough,
                )
            }
            Button(
                onClick = onBuy,
                enabled = !isOwned && !isBusy,
                modifier =
                    Modifier
                        .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                        .testTag("shop_hero_buy_button"),
                shape = RoundedCornerShape(6.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = ShopAmberCta,
                        contentColor = ShopOnAmber,
                        disabledContainerColor = CarbonElevated,
                        disabledContentColor = SupplyEmerald,
                    ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            ) {
                if (isBusy && !isOwned) {
                    CircularProgressIndicator(
                        modifier =
                            Modifier
                                .size(16.dp)
                                .testTag("shop_hero_busy_spinner"),
                        strokeWidth = 2.dp,
                        color = ShopAmberPrimary,
                    )
                } else {
                    Text(
                        text = if (isOwned) "OWNED" else hero.displayPrice,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("shop_hero_offer_banner"),
        color = ShopHeroSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ShopAmberPrimary),
    ) {
        val stripBackground =
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ShopAmberCta.copy(alpha = 0.16f),
                        0.45f to Color.Transparent,
                    ),
                ).padding(horizontal = if (isPortrait) 14.dp else 18.dp, vertical = 14.dp)

        if (isPortrait || expandedFontScale) {
            Column(
                modifier = stripBackground,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                heroDetails(Modifier.fillMaxWidth())
                heroActions()
            }
        } else {
            Row(
                modifier = stripBackground,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                heroDetails(Modifier.weight(1f))
                Spacer(modifier = Modifier.width(12.dp))
                heroActions()
            }
        }
    }
}

@Composable
private fun ShopCatalogCard(
    item: ShopOfferItem,
    isOwned: Boolean,
    isEquipped: Boolean,
    isBusy: Boolean,
    modifier: Modifier = Modifier,
    onAction: () -> Unit,
) {
    val expandedFontScale = isExpandedFontScale()
    Surface(
        modifier = modifier.testTag("shop_card_${item.id}"),
        color = ShopCardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, WarmCarbonBorder),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (item.tab) {
                    ShopTab.BUNDLES -> {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(88.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ObsidianBackdrop)
                                    .border(1.dp, WarmCarbonBorder, RoundedCornerShape(6.dp)),
                        ) {
                            item.artRes?.let { resId ->
                                AsyncHeroArtImage(
                                    resId = resId,
                                    contentDescription = item.title,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            item.badgeText?.let { badge ->
                                Surface(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp),
                                    color = ObsidianBackdrop.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, SupplyEmerald),
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SupplyEmerald,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    ShopTab.ATOM_CORES -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = ShopAmberPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                            item.badgeText?.let { badge ->
                                val isBonus = badge.contains("BONUS")
                                Surface(
                                    color = Color.Transparent,
                                    shape = RoundedCornerShape(4.dp),
                                    border = if (isBonus) BorderStroke(1.dp, SupplyEmerald) else null,
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isBonus) SupplyEmerald else HudTextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    ShopTab.SUPPLIES -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = if (item.isCyanAccent) AegisCyan else ShopAmberPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                            item.badgeText?.let { badge ->
                                Surface(
                                    color = Color.Transparent,
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, if (item.isCyanAccent) AegisCyan else SupplyEmerald),
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.isCyanAccent) AegisCyan else SupplyEmerald,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    ShopTab.SILO_SKINS -> {
                        item.badgeText?.let { badge ->
                            Surface(
                                color = AegisCyan.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.7f)),
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AegisCyan,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (expandedFontScale) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary,
                    maxLines = if (expandedFontScale) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val ctaLabel =
                when {
                    isEquipped -> stringResource(R.string.equipped)
                    isOwned && item.currency == ShopPurchaseCurrency.ATOM_CORES -> stringResource(R.string.equip)
                    isOwned -> "OWNED"
                    else -> item.displayPrice
                }

            if (item.currency == ShopPurchaseCurrency.ATOM_CORES && !isEquipped) {
                OutlinedButton(
                    onClick = onAction,
                    enabled = !isBusy,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                            .testTag("shop_buy_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (isOwned) SupplyEmerald else AegisCyan),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isOwned) SupplyEmerald else AegisCyan,
                        ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = if (isOwned) SupplyEmerald else AegisCyan,
                        )
                    } else {
                        Text(
                            text = ctaLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                val container =
                    when {
                        isEquipped || isOwned -> CarbonElevated
                        item.isCyanAccent -> ShopCyanCta
                        else -> ShopAmberCta
                    }
                val content =
                    when {
                        isEquipped || isOwned -> SupplyEmerald
                        item.isCyanAccent -> ShopOnCyan
                        else -> ShopOnAmber
                    }
                Button(
                    onClick = onAction,
                    enabled = !isBusy && !isOwned && !isEquipped,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                            .testTag("shop_buy_${item.id}"),
                    shape = RoundedCornerShape(6.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = container,
                            contentColor = content,
                            disabledContainerColor = CarbonElevated,
                            disabledContentColor = SupplyEmerald,
                        ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (isBusy && !isOwned && !isEquipped) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = ShopAmberPrimary,
                        )
                    } else {
                        Text(
                            text = ctaLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }
    }
}
