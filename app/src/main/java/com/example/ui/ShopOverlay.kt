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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.monetization.HeroOfferConfig
import com.example.monetization.MonetizationUiState
import com.example.monetization.ShopOfferItem
import com.example.monetization.ShopPurchaseCurrency
import com.example.monetization.ShopTab
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald
import java.text.NumberFormat
import java.util.Locale

private val ShopModalSurface = Color(0xFF161C26)
private val ShopHeroSurface = Color(0xFF1A202A)
private val ShopCardSurface = Color(0xFF242A35)
private val ShopOutlineWarm = Color(0xFF534434)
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
    onPurchaseProduct: (String) -> Unit,
    onEquipSkin: (SiloSkin) -> Unit,
    onDismissStatus: () -> Unit,
    onClose: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(ShopTab.BUNDLES) }
    val fmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val expandedFontScale = isExpandedFontScale()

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

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(ObsidianBackdrop.copy(alpha = 0.84f))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("shop_overlay_root"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier =
                Modifier
                    .widthIn(max = 1040.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f),
            color = ShopModalSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ShopOutlineWarm),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                ShopHeaderBar(
                    state = state,
                    formattedCores = fmt.format(state.atomCores),
                    onSignInOrSync = onSignInOrSync,
                    onClose = onClose,
                )

                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(ShopOutlineWarm),
                )

                // Scrollable Modal Body (ensures zero clipping on compact landscape viewports)
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Optional Inline Status / Error / Offline Retry Banner
                    state.statusMessage?.let { message ->
                        val bannerAccent = if (state.isErrorMessage) SignalCrimson else SupplyEmerald
                        Surface(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag("shop_status_banner"),
                            color = bannerAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.65f)),
                        ) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = HudTextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onDismissStatus,
                                    modifier =
                                        Modifier
                                            .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                                            .testTag("shop_status_dismiss_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.close),
                                        tint = HudTextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Horizontal Timed-Offer Hero Strip
                    TimedHeroOfferStrip(
                        hero = state.catalog.heroOffer,
                        isOwned = heroOwned,
                        isBusy = state.isBusy,
                        onBuy = { onPurchaseProduct(state.catalog.heroOffer.productId) },
                    )

                    // 3-Tab Selector Row + SERVER VERIFIED indicator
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

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = SupplyEmerald,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(R.string.shop_server_verified),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SupplyEmerald,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(ShopOutlineWarm),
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
                                    item.currency == ShopPurchaseCurrency.ATOM_CORES && isSkinUnlocked -> true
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

                        if (expandedFontScale) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                tabItems.forEach { item ->
                                    renderCatalogCard(item, Modifier.fillMaxWidth())
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                tabItems.forEach { item ->
                                    renderCatalogCard(item, Modifier.weight(1f))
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
    onSignInOrSync: () -> Unit,
    onClose: () -> Unit,
) {
    val expandedFontScale = isExpandedFontScale()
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
                    "OFFLINE · CACHED ENTITLEMENTS",
                    OrdnanceAmber,
                    Icons.Filled.CloudOff,
                )
            }

            CloudSyncStatus.GUEST_LOCAL -> {
                Triple(
                    "LOCAL CACHE · SIGN IN TO SYNC",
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
            border = BorderStroke(1.dp, ShopOutlineWarm),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = null,
                    tint = ShopAmberPrimary,
                    modifier = Modifier.size(16.dp),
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

    val signInSyncButton: @Composable () -> Unit = {
        ScalableOutlinedActionButton(
            text = stringResource(R.string.shop_sign_in_sync),
            onClick = onSignInOrSync,
            modifier = Modifier.testTag("shop_sign_in_sync_button"),
            enabled = !state.isBusy,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, AegisCyan),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AegisCyan),
            textStyle = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            textColor = AegisCyan,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    val closeButton: @Composable () -> Unit = {
        IconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .defaultMinSize(minWidth = MinTouchTargetDp, minHeight = MinTouchTargetDp)
                    .border(1.dp, ShopOutlineWarm, RoundedCornerShape(6.dp))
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

    if (expandedFontScale) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(ShopModalSurface)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shop_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.Bold,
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
                Text(
                    text = stringResource(R.string.shop_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                cloudSyncPill()
            }

            // Right: Currency Readout, Sign In / Sync, Close
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                atomCoresPill()
                signInSyncButton()
                closeButton()
            }
        }
    }
}

@Composable
private fun TimedHeroOfferStrip(
    hero: HeroOfferConfig,
    isOwned: Boolean,
    isBusy: Boolean,
    onBuy: () -> Unit,
) {
    val expandedFontScale = isExpandedFontScale()
    val heroDetails: @Composable (Modifier) -> Unit = { detailsModifier ->
        Column(
            modifier = detailsModifier,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                color = ShopAmberCta.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, ShopAmberPrimary),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = ShopAmberPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = hero.badgeText,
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
            ScalablePrimaryButton(
                text = if (isOwned) "OWNED" else hero.displayPrice,
                onClick = onBuy,
                modifier = Modifier.testTag("shop_hero_buy_button"),
                enabled = !isOwned && !isBusy,
                shape = RoundedCornerShape(6.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = ShopAmberCta,
                        contentColor = ShopOnAmber,
                        disabledContainerColor = CarbonElevated,
                        disabledContentColor = SupplyEmerald,
                    ),
                textStyle = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            )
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
                ).padding(horizontal = 18.dp, vertical = 14.dp)

        if (expandedFontScale) {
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
        border = BorderStroke(1.dp, ShopOutlineWarm),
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
                                    .border(1.dp, ShopOutlineWarm, RoundedCornerShape(6.dp)),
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

                    ShopTab.SILO_SKINS -> {
                        Unit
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
                val accentColor = if (isOwned) SupplyEmerald else AegisCyan
                ScalableOutlinedActionButton(
                    text = ctaLabel,
                    onClick = onAction,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("shop_buy_${item.id}"),
                    enabled = !isBusy,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, accentColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                    textStyle = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    textColor = accentColor,
                )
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
                ScalablePrimaryButton(
                    text = ctaLabel,
                    onClick = onAction,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("shop_buy_${item.id}"),
                    enabled = !isBusy && !isOwned && !isEquipped,
                    shape = RoundedCornerShape(6.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = container,
                            contentColor = content,
                            disabledContainerColor = CarbonElevated,
                            disabledContentColor = SupplyEmerald,
                        ),
                    textStyle = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}
