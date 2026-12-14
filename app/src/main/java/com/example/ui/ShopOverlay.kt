package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CareerProfile
import com.example.data.SiloSkin
import com.example.monetization.MonetizationUiState
import com.example.monetization.ShopProduct
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.OrdnanceAmber
import com.example.ui.theme.SupplyEmerald
import java.text.NumberFormat
import java.util.Locale

/**
 * Landscape Supply Shop modal matching the approved Stitch layout:
 * Left column: Featured Starter Bundle + Permanent Remove Ads Pass.
 * Right column: Atom Core Packs (3-column grid) + Silo Armor Packs (2-column grid).
 */
@Composable
fun ShopOverlay(
    profile: CareerProfile,
    monetizationState: MonetizationUiState,
    onPurchase: (ShopProduct) -> Unit,
    onRestorePurchases: () -> Unit,
    onClose: () -> Unit
) {
    val fmt = NumberFormat.getIntegerInstance(Locale.US)
    val isOnline = monetizationState.isOnline

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackdrop.copy(alpha = 0.86f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.98f)
                .testTag("shop_overlay"),
            color = CarbonSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, CarbonBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CarbonSurface)
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.shop_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = HudTextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isOnline) {
                                stringResource(R.string.shop_subtitle)
                            } else {
                                "${stringResource(R.string.shop_subtitle)} • ${stringResource(R.string.offline_hint)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnline) HudTextMuted else OrdnanceAmber
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Atom Cores currency pill
                        Surface(
                            modifier = Modifier.testTag("shop_cores_balance_pill"),
                            color = ObsidianBackdrop,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CarbonBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Hexagon,
                                    contentDescription = null,
                                    tint = OrdnanceAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${fmt.format(profile.atomCoresBalance)} ${stringResource(R.string.atom_cores_label)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HudTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }

                        // Restore Purchases action
                        OutlinedButton(
                            onClick = onRestorePurchases,
                            enabled = isOnline,
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("shop_restore_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CarbonBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = HudTextSecondary,
                                disabledContentColor = HudTextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.restore_purchases),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        // Close button
                        Surface(
                            color = ObsidianBackdrop.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CarbonBorder)
                        ) {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("shop_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.close),
                                    tint = HudTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CarbonBorder)
                )

                // Body: 2-column landscape grid (5 / 7 split)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // LEFT COLUMN (5 cols): Featured Starter Bundle + Permanent Remove Ads Pass
                    Column(
                        modifier = Modifier.weight(5f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeaturedStarterBundleCard(
                            price = monetizationState.priceFor(ShopProduct.STARTER_BUNDLE),
                            claimed = profile.starterBundleClaimed,
                            enabled = isOnline && !profile.starterBundleClaimed,
                            onPurchase = { onPurchase(ShopProduct.STARTER_BUNDLE) }
                        )

                        RemoveAdsPassCard(
                            price = monetizationState.priceFor(ShopProduct.REMOVE_ADS),
                            owned = profile.removeAdsOwned,
                            enabled = isOnline && !profile.removeAdsOwned,
                            onPurchase = { onPurchase(ShopProduct.REMOVE_ADS) }
                        )
                    }

                    // RIGHT COLUMN (7 cols): Atom Core Packs + Silo Armor Packs
                    Column(
                        modifier = Modifier.weight(7f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Atom Core Packs
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "ATOM CORE PACKS",
                                style = MaterialTheme.typography.labelLarge,
                                color = HudTextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CorePackCard(
                                    product = ShopProduct.CORES_500,
                                    price = monetizationState.priceFor(ShopProduct.CORES_500),
                                    enabled = isOnline,
                                    highlighted = false,
                                    badgeColor = null,
                                    modifier = Modifier.weight(1f),
                                    onPurchase = { onPurchase(ShopProduct.CORES_500) }
                                )
                                CorePackCard(
                                    product = ShopProduct.CORES_1500,
                                    price = monetizationState.priceFor(ShopProduct.CORES_1500),
                                    enabled = isOnline,
                                    highlighted = true,
                                    badgeColor = AegisCyan,
                                    modifier = Modifier.weight(1f),
                                    onPurchase = { onPurchase(ShopProduct.CORES_1500) }
                                )
                                CorePackCard(
                                    product = ShopProduct.CORES_5000,
                                    price = monetizationState.priceFor(ShopProduct.CORES_5000),
                                    enabled = isOnline,
                                    highlighted = false,
                                    badgeColor = SupplyEmerald,
                                    modifier = Modifier.weight(1f),
                                    onPurchase = { onPurchase(ShopProduct.CORES_5000) }
                                )
                            }
                        }

                        // Silo Armor Packs
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "SILO ARMOR PACKS",
                                style = MaterialTheme.typography.labelLarge,
                                color = HudTextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SkinPackCard(
                                    product = ShopProduct.SKIN_ARCTIC_TITAN,
                                    skin = SiloSkin.ARCTIC_AEGIS,
                                    price = monetizationState.priceFor(ShopProduct.SKIN_ARCTIC_TITAN),
                                    owned = profile.isSkinOwned(SiloSkin.ARCTIC_AEGIS),
                                    enabled = isOnline && !profile.isSkinOwned(SiloSkin.ARCTIC_AEGIS),
                                    accentColor = AegisCyan,
                                    filledCta = false,
                                    modifier = Modifier.weight(1f),
                                    onPurchase = { onPurchase(ShopProduct.SKIN_ARCTIC_TITAN) }
                                )
                                SkinPackCard(
                                    product = ShopProduct.SKIN_SOLAR_VANGUARD,
                                    skin = SiloSkin.SOLAR_TITAN,
                                    price = monetizationState.priceFor(ShopProduct.SKIN_SOLAR_VANGUARD),
                                    owned = profile.isSkinOwned(SiloSkin.SOLAR_TITAN),
                                    enabled = isOnline && !profile.isSkinOwned(SiloSkin.SOLAR_TITAN),
                                    accentColor = OrdnanceAmber,
                                    filledCta = true,
                                    modifier = Modifier.weight(1f),
                                    onPurchase = { onPurchase(ShopProduct.SKIN_SOLAR_VANGUARD) }
                                )
                            }
                        }
                    }
                }

                // Optional status feedback strip
                val message = monetizationState.statusMessage
                if (!message.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBackdrop.copy(alpha = 0.85f))
                            .border(width = 1.dp, color = AegisCyan.copy(alpha = 0.35f))
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                            .testTag("shop_status_banner")
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = AegisCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedStarterBundleCard(
    price: String,
    claimed: Boolean,
    enabled: Boolean,
    onPurchase: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shop_card_starter_bundle"),
        color = CarbonElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, if (claimed) SupplyEmerald else OrdnanceAmber)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FEATURED BUNDLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = OrdnanceAmber,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(SupplyEmerald.copy(alpha = 0.16f))
                        .border(1.dp, SupplyEmerald, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (claimed) "CLAIMED" else "ONE-TIME OFFER",
                        style = MaterialTheme.typography.labelSmall,
                        color = SupplyEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = ShopProduct.STARTER_BUNDLE.title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = ShopProduct.STARTER_BUNDLE.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Inventory2,
                        contentDescription = null,
                        tint = OrdnanceAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "+2,500 CORES",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrdnanceAmber,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = onPurchase,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .testTag("shop_buy_starter_bundle"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrdnanceAmber,
                        contentColor = ObsidianBackdrop,
                        disabledContainerColor = CarbonSurface,
                        disabledContentColor = if (claimed) SupplyEmerald else HudTextMuted
                    )
                ) {
                    Text(
                        text = if (claimed) "CLAIMED" else price,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoveAdsPassCard(
    price: String,
    owned: Boolean,
    enabled: Boolean,
    onPurchase: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shop_card_remove_ads"),
        color = CarbonElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, if (owned) SupplyEmerald else AegisCyan)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PERMANENT UPGRADE",
                    style = MaterialTheme.typography.labelSmall,
                    color = AegisCyan,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = if (owned) SupplyEmerald else AegisCyan,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = ShopProduct.REMOVE_ADS.title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = ShopProduct.REMOVE_ADS.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            OutlinedButton(
                onClick = onPurchase,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("shop_buy_remove_ads"),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.2.dp, if (owned) SupplyEmerald else AegisCyan),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = AegisCyan,
                    disabledContentColor = if (owned) SupplyEmerald else HudTextMuted
                )
            ) {
                Text(
                    text = if (owned) "OWNED" else price,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CorePackCard(
    product: ShopProduct,
    price: String,
    enabled: Boolean,
    highlighted: Boolean,
    badgeColor: Color?,
    modifier: Modifier = Modifier,
    onPurchase: () -> Unit
) {
    Surface(
        modifier = modifier.testTag("shop_card_${product.name.lowercase()}"),
        color = CarbonElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) AegisCyan else CarbonBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Hexagon,
                    contentDescription = null,
                    tint = OrdnanceAmber,
                    modifier = Modifier.size(20.dp)
                )
                if (product.badge != null && badgeColor != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.16f))
                            .border(1.dp, badgeColor, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = product.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = product.title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (highlighted) {
                Button(
                    onClick = onPurchase,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .testTag("shop_buy_${product.name.lowercase()}"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrdnanceAmber,
                        contentColor = ObsidianBackdrop,
                        disabledContainerColor = CarbonSurface,
                        disabledContentColor = HudTextMuted
                    )
                ) {
                    Text(
                        text = price,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onPurchase,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .testTag("shop_buy_${product.name.lowercase()}"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonSurface,
                        contentColor = HudTextPrimary,
                        disabledContentColor = HudTextMuted
                    )
                ) {
                    Text(
                        text = price,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SkinPackCard(
    product: ShopProduct,
    skin: SiloSkin,
    price: String,
    owned: Boolean,
    enabled: Boolean,
    accentColor: Color,
    filledCta: Boolean,
    modifier: Modifier = Modifier,
    onPurchase: () -> Unit
) {
    val armorColor = Color(skin.armorR, skin.armorG, skin.armorB)
    val shieldColor = Color(skin.shieldR, skin.shieldG, skin.shieldB)

    Surface(
        modifier = modifier.testTag("shop_card_${product.name.lowercase()}"),
        color = CarbonElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (owned) SupplyEmerald.copy(alpha = 0.7f) else CarbonBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Tactical Silo Armor Swatch Preview
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.radialGradient(
                            0.0f to shieldColor.copy(alpha = 0.32f),
                            0.75f to ObsidianBackdrop,
                            1.0f to ObsidianBackdrop
                        )
                    )
                    .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(armorColor)
                        .border(2.5.dp, shieldColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = shieldColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = product.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = product.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = HudTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (filledCta && !owned) {
                    Button(
                        onClick = onPurchase,
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .testTag("shop_buy_${product.name.lowercase()}"),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = OrdnanceAmber,
                            contentColor = ObsidianBackdrop,
                            disabledContainerColor = CarbonSurface,
                            disabledContentColor = HudTextMuted
                        )
                    ) {
                        Text(
                            text = price,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onPurchase,
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .testTag("shop_buy_${product.name.lowercase()}"),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(1.2.dp, if (owned) SupplyEmerald else accentColor),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = accentColor,
                            disabledContentColor = if (owned) SupplyEmerald else HudTextMuted
                        )
                    ) {
                        Text(
                            text = if (owned) "OWNED" else price,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
