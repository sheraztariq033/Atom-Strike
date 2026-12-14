package com.example.monetization

import com.example.data.SiloSkin

enum class RewardedAdPlacement {
    SECOND_WIND,
    DOUBLE_CORES,
    DRAFT_REROLL
}

enum class ShopProductType {
    CONSUMABLE_CORES,
    STARTER_BUNDLE,
    REMOVE_ADS,
    SKIN_PACK
}

enum class ShopProduct(
    val productId: String,
    val title: String,
    val subtitle: String,
    val badge: String?,
    val type: ShopProductType,
    val fallbackPrice: String,
    val coresAmount: Int = 0,
    val unlockedSkins: Set<SiloSkin> = emptySet(),
    val bonusRerolls: Int = 0
) {
    STARTER_BUNDLE(
        productId = "atom_strike_starter_bundle",
        title = "STARTER BUNDLE",
        subtitle = "2,500 Atom Cores + Obsidian Stealth Silo Skin + 3 Bonus Rerolls",
        badge = "ONE-TIME OFFER",
        type = ShopProductType.STARTER_BUNDLE,
        fallbackPrice = "$2.99",
        coresAmount = 2500,
        unlockedSkins = setOf(SiloSkin.OBSIDIAN_STEALTH),
        bonusRerolls = 3
    ),
    REMOVE_ADS(
        productId = "atom_strike_remove_ads",
        title = "REMOVE ADS PASS",
        subtitle = "Skip all rewarded video playback permanently and claim bonuses instantly",
        badge = null,
        type = ShopProductType.REMOVE_ADS,
        fallbackPrice = "$4.99"
    ),
    CORES_500(
        productId = "atom_strike_cores_500",
        title = "500 CORES",
        subtitle = "500 Atom Cores",
        badge = null,
        type = ShopProductType.CONSUMABLE_CORES,
        fallbackPrice = "$0.99",
        coresAmount = 500
    ),
    CORES_1500(
        productId = "atom_strike_cores_1500",
        title = "1,500 CORES",
        subtitle = "1,500 Atom Cores",
        badge = "POPULAR",
        type = ShopProductType.CONSUMABLE_CORES,
        fallbackPrice = "$2.99",
        coresAmount = 1500
    ),
    CORES_5000(
        productId = "atom_strike_cores_5000",
        title = "5,000 CORES",
        subtitle = "5,000 Atom Cores",
        badge = "BEST VALUE",
        type = ShopProductType.CONSUMABLE_CORES,
        fallbackPrice = "$7.99",
        coresAmount = 5000
    ),
    SKIN_ARCTIC_TITAN(
        productId = "atom_strike_skin_arctic_aegis",
        title = "ARCTIC TITAN SKIN",
        subtitle = "SILO SKIN",
        badge = null,
        type = ShopProductType.SKIN_PACK,
        fallbackPrice = "$1.99",
        unlockedSkins = setOf(SiloSkin.ARCTIC_AEGIS)
    ),
    SKIN_SOLAR_VANGUARD(
        productId = "atom_strike_skin_solar_vanguard",
        title = "SOLAR VANGUARD PACK",
        subtitle = "ARMOR PACK",
        badge = null,
        type = ShopProductType.SKIN_PACK,
        fallbackPrice = "$3.99",
        unlockedSkins = setOf(SiloSkin.SOLAR_TITAN)
    );

    companion object {
        fun fromProductId(productId: String): ShopProduct? =
            entries.firstOrNull { it.productId == productId }
    }
}

data class SkuListing(
    val product: ShopProduct,
    val formattedPrice: String = product.fallbackPrice,
    val isAvailable: Boolean = true
)

data class MonetizationUiState(
    val initialized: Boolean = false,
    val isOnline: Boolean = true,
    val billingReady: Boolean = false,
    val rewardedAdReady: Map<RewardedAdPlacement, Boolean> = emptyMap(),
    val skuListings: Map<ShopProduct, SkuListing> = defaultSkuListings(),
    val isExternalOverlayActive: Boolean = false,
    val statusMessage: String? = null
) {
    fun priceFor(product: ShopProduct): String =
        skuListings[product]?.formattedPrice ?: product.fallbackPrice

    fun isRewardedAdReady(placement: RewardedAdPlacement): Boolean =
        isOnline && (rewardedAdReady[placement] == true)

    companion object {
        fun defaultSkuListings(): Map<ShopProduct, SkuListing> =
            ShopProduct.entries.associateWith { product ->
                SkuListing(product = product, formattedPrice = product.fallbackPrice, isAvailable = true)
            }
    }
}

sealed interface RewardedAdResult {
    data object RewardEarned : RewardedAdResult
    data object DismissedWithoutReward : RewardedAdResult
    data class Unavailable(val reason: String) : RewardedAdResult
}

data class VerifiedPurchase(
    val purchaseToken: String,
    val productId: String,
    val orderId: String,
    val isRestored: Boolean = false
)
