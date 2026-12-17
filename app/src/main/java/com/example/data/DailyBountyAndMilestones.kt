package com.example.data

const val MILLIS_PER_UTC_DAY: Long = 86_400_000L

fun currentUtcEpochDay(nowMs: Long = System.currentTimeMillis()): Long {
    val quotient = nowMs / MILLIS_PER_UTC_DAY
    return if (nowMs < 0L && nowMs % MILLIS_PER_UTC_DAY != 0L) quotient - 1L else quotient
}

enum class MilestoneTier(
    val label: String,
    val accentHex: Long,
) {
    BRONZE("BRONZE", 0xFFCD7F32),
    SILVER("SILVER", 0xFFC0D0E0),
    GOLD("GOLD", 0xFFFFD166),
    OBSIDIAN("OBSIDIAN", 0xFFB388FF),
}

data class CareerMilestoneTierStatus(
    val tier: MilestoneTier,
    val target: Int,
    val unlocked: Boolean,
)

data class CareerMilestoneCategory(
    val id: String,
    val title: String,
    val unitLabel: String,
    val currentValue: Int,
    val tiers: List<CareerMilestoneTierStatus>,
) {
    val unlockedCount: Int
        get() = tiers.count { it.unlocked }

    val highestUnlockedTier: MilestoneTier?
        get() = tiers.lastOrNull { it.unlocked }?.tier

    val nextTier: CareerMilestoneTierStatus?
        get() = tiers.firstOrNull { !it.unlocked }

    val progressToNextFraction: Float
        get() {
            val next = nextTier ?: return 1f
            return if (next.target <= 0) 1f else (currentValue.toFloat() / next.target.toFloat()).coerceIn(0f, 1f)
        }
}

data class CareerMilestoneSummary(
    val categories: List<CareerMilestoneCategory>,
) {
    val unlockedCount: Int
        get() = categories.sumOf { it.unlockedCount }

    val totalCount: Int
        get() = categories.sumOf { it.tiers.size }
}

object CareerMilestoneLadder {
    fun evaluate(profile: CareerProfile): CareerMilestoneSummary {
        val categories =
            listOf(
                buildCategory(
                    id = "kills",
                    title = "HOSTILES NEUTRALIZED",
                    unitLabel = "Kills",
                    currentValue = profile.totalKills,
                    targets = listOf(100, 500, 1_500, 5_000),
                ),
                buildCategory(
                    id = "bosses",
                    title = "COLOSSUS SLAYER",
                    unitLabel = "Bosses",
                    currentValue = profile.totalBossesDefeated,
                    targets = listOf(1, 5, 15, 40),
                ),
                buildCategory(
                    id = "wave",
                    title = "WAVE VANGUARD",
                    unitLabel = "Best Wave",
                    currentValue = profile.highestWave,
                    targets = listOf(5, 10, 15, 25),
                ),
                buildCategory(
                    id = "runs",
                    title = "SORTIE VETERAN",
                    unitLabel = "Sorties",
                    currentValue = profile.totalRuns,
                    targets = listOf(3, 10, 25, 60),
                ),
            )
        return CareerMilestoneSummary(categories = categories)
    }

    private fun buildCategory(
        id: String,
        title: String,
        unitLabel: String,
        currentValue: Int,
        targets: List<Int>,
    ): CareerMilestoneCategory {
        val safeValue = currentValue.coerceAtLeast(0)
        val tierStatuses =
            MilestoneTier.entries.zip(targets) { tier, target ->
                CareerMilestoneTierStatus(
                    tier = tier,
                    target = target,
                    unlocked = safeValue >= target,
                )
            }
        return CareerMilestoneCategory(
            id = id,
            title = title,
            unitLabel = unitLabel,
            currentValue = safeValue,
            tiers = tierStatuses,
        )
    }
}
