package com.example.game

import com.example.data.HangarUpgradeRanks
import com.example.data.UpgradeId

/**
 * Snapshot of the tactical non-spam weapon magazine, thermal heat, and reload cycle.
 */
data class WeaponSystemState(
    val ammo: Int = DEFAULT_BASE_MAGAZINE,
    val maxAmmo: Int = DEFAULT_BASE_MAGAZINE,
    val heat: Float = 0f,
    val isOverheated: Boolean = false,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 1f,
) {
    val canFire: Boolean
        get() = !isOverheated && !isReloading && ammo > 0

    companion object {
        const val DEFAULT_BASE_MAGAZINE = 6
    }
}

/**
 * Tactical non-spam weapon controller enforcing magazine capacity, thermal buildup/overheat venting,
 * and automatic reload cycling scaled by Hangar and in-run upgrades.
 */
class TacticalWeaponController {
    var maxAmmo: Int = WeaponSystemState.DEFAULT_BASE_MAGAZINE
        private set
    var ammo: Int = maxAmmo
        private set
    var heat: Float = 0f
        private set
    var isOverheated: Boolean = false
        private set
    var isReloading: Boolean = false
        private set

    private var reloadTimer: Float = 0f
    private var reloadDuration: Float = BASE_RELOAD_SEC
    private var overheatTimer: Float = 0f
    private var idleAmmoRegenTimer: Float = 0f
    private var heatPerShot: Float = BASE_HEAT_PER_SHOT
    private var coolRatePerSec: Float = BASE_COOL_RATE_PER_SEC

    fun reset(
        hangar: HangarUpgradeRanks = HangarUpgradeRanks(),
        stacks: Map<UpgradeId, Int> = emptyMap(),
    ) {
        recomputeUpgrades(hangar, stacks, refillAmmo = true)
        heat = 0f
        isOverheated = false
        isReloading = false
        reloadTimer = 0f
        overheatTimer = 0f
        idleAmmoRegenTimer = 0f
    }

    fun recomputeUpgrades(
        hangar: HangarUpgradeRanks,
        stacks: Map<UpgradeId, Int>,
        refillAmmo: Boolean = false,
    ) {
        val autoloaderStacks = stacks[UpgradeId.RAPID_AUTOLOADER] ?: 0
        val salvoStacks = stacks[UpgradeId.TWIN_SALVO] ?: 0
        val reactorStacks = stacks[UpgradeId.SUPERWEAPON_REACTOR] ?: 0

        val nextMaxAmmo =
            (
                WeaponSystemState.DEFAULT_BASE_MAGAZINE +
                    hangar.fireRateRank +
                    autoloaderStacks * 2 +
                    salvoStacks
            ).coerceIn(6, 18)
        val delta = (nextMaxAmmo - maxAmmo).coerceAtLeast(0)
        maxAmmo = nextMaxAmmo
        if (refillAmmo) {
            ammo = maxAmmo
        } else {
            ammo = (ammo + delta).coerceAtMost(maxAmmo)
        }

        val reloadSpeedMult = 1f + hangar.fireRateRank * 0.08f + autoloaderStacks * 0.14f
        reloadDuration = (BASE_RELOAD_SEC / reloadSpeedMult).coerceIn(0.65f, BASE_RELOAD_SEC)

        val coolingMult = 1f + hangar.reactorRank * 0.08f + reactorStacks * 0.12f + autoloaderStacks * 0.06f
        heatPerShot =
            (BASE_HEAT_PER_SHOT / (1f + autoloaderStacks * 0.10f + hangar.fireRateRank * 0.04f)).coerceIn(0.08f, BASE_HEAT_PER_SHOT)
        coolRatePerSec = BASE_COOL_RATE_PER_SEC * coolingMult
    }

    fun canFire(): Boolean = !isOverheated && !isReloading && ammo > 0

    /**
     * Attempts to consume 1 round and add thermal load. Returns true if the shot is allowed.
     */
    fun consumeShot(overdriveActive: Boolean = false): Boolean {
        if (!canFire()) return false
        ammo = (ammo - 1).coerceAtLeast(0)
        idleAmmoRegenTimer = 0f

        val heatGain = if (overdriveActive) heatPerShot * 0.55f else heatPerShot
        heat = (heat + heatGain).coerceIn(0f, 1f)
        if (heat >= 1f) {
            isOverheated = true
            overheatTimer = OVERHEAT_VENT_SEC
        }
        if (ammo <= 0 && !isReloading) {
            startReload()
        }
        return true
    }

    fun startReload() {
        if (isReloading || ammo >= maxAmmo) return
        isReloading = true
        reloadTimer = reloadDuration
    }

    fun step(dt: Float) {
        if (dt <= 0f) return

        if (isOverheated) {
            overheatTimer = (overheatTimer - dt).coerceAtLeast(0f)
            heat = (overheatTimer / OVERHEAT_VENT_SEC).coerceIn(0f, 1f)
            if (overheatTimer <= 0f) {
                isOverheated = false
                heat = 0f
            }
        } else if (heat > 0f) {
            heat = (heat - coolRatePerSec * dt).coerceAtLeast(0f)
        }

        if (isReloading) {
            reloadTimer = (reloadTimer - dt).coerceAtLeast(0f)
            if (reloadTimer <= 0f) {
                isReloading = false
                ammo = maxAmmo
            }
        } else if (ammo < maxAmmo) {
            // Passive tactical top-off when holding fire briefly
            idleAmmoRegenTimer += dt
            val regenInterval = (reloadDuration * 0.55f).coerceAtLeast(0.45f)
            if (idleAmmoRegenTimer >= regenInterval) {
                idleAmmoRegenTimer -= regenInterval
                ammo = (ammo + 1).coerceAtMost(maxAmmo)
            }
        }
    }

    fun snapshot(): WeaponSystemState {
        val reloadFrac =
            when {
                isOverheated -> (1f - overheatTimer / OVERHEAT_VENT_SEC).coerceIn(0f, 1f)
                isReloading -> (1f - reloadTimer / reloadDuration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                else -> 1f
            }
        return WeaponSystemState(
            ammo = ammo,
            maxAmmo = maxAmmo,
            heat = heat,
            isOverheated = isOverheated,
            isReloading = isReloading,
            reloadProgress = reloadFrac,
        )
    }

    companion object {
        const val BASE_RELOAD_SEC = 1.55f
        const val OVERHEAT_VENT_SEC = 1.75f
        const val BASE_HEAT_PER_SHOT = 0.16f
        const val BASE_COOL_RATE_PER_SEC = 0.24f
    }
}
