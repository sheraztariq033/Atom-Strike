package com.example.data

/**
 * Story Mode campaign chapter definition spanning 6 distinct architectural cities,
 * each with unique landmarks, dynamic weather progression, and enemy escalations.
 */
data class StoryChapter(
    val chapterNumber: Int,
    val codeName: String,
    val subtitle: String,
    val map: BattleMap,
    val targetWaves: Int,
    val weatherSequence: List<WeatherPhase>,
    val featuredEnemy: EnemyArchetype,
    val rewardAlloy: Int,
    val architectureBadge: String,
)

object StoryCampaignCatalog {
    val chapters: List<StoryChapter> =
        listOf(
            StoryChapter(
                chapterNumber = 1,
                codeName = "MIDTOWN BREACH",
                subtitle = "Haven Alpha · Reclaim & Seed New York",
                map = BattleMap.NEW_YORK,
                targetWaves = 3,
                weatherSequence =
                    listOf(
                        WeatherPhase.DAWN_MIST,
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.CRIMSON_DUSK,
                    ),
                featuredEnemy = EnemyArchetype.JUGGERNAUT_EXCAVATOR,
                rewardAlloy = 250,
                architectureBadge = "HAVEN ALPHA",
            ),
            StoryChapter(
                chapterNumber = 2,
                codeName = "NEON MONORAIL",
                subtitle = "Neo-Tokyo · Purge Cyber-Serpents & Restore Flora",
                map = BattleMap.TOKYO,
                targetWaves = 3,
                weatherSequence =
                    listOf(
                        WeatherPhase.CRIMSON_DUSK,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.CYBER_SERPENT,
                rewardAlloy = 350,
                architectureBadge = "CYBER PAGODA",
            ),
            StoryChapter(
                chapterNumber = 3,
                codeName = "THAMES IRONCLAD",
                subtitle = "London Fallout · Shatter Gestalt Hive & Bio-Dome",
                map = BattleMap.LONDON,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.DAWN_MIST,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.GESTALT_SWARM_HIVE,
                rewardAlloy = 450,
                architectureBadge = "NEO-GOTHIC",
            ),
            StoryChapter(
                chapterNumber = 4,
                codeName = "SEINE RADIANCE",
                subtitle = "Paris Bastion · Break Gravity Wells & Replant",
                map = BattleMap.PARIS,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.CRIMSON_DUSK,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.GRAVITY_ARCHITECT,
                rewardAlloy = 550,
                architectureBadge = "HAUSSMANN",
            ),
            StoryChapter(
                chapterNumber = 5,
                codeName = "SOLAR CITADEL",
                subtitle = "Cairo Oasis · Topple Plasma Forge & Irrigate",
                map = BattleMap.CAIRO,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.SANDSTORM,
                        WeatherPhase.CRIMSON_DUSK,
                    ),
                featuredEnemy = EnemyArchetype.PLASMA_FORGE_TITAN,
                rewardAlloy = 650,
                architectureBadge = "PYRAMIDAL",
            ),
            StoryChapter(
                chapterNumber = 6,
                codeName = "IRON WINTER",
                subtitle = "Neo-Moscow · Down the Sky Fortress & Heal Earth",
                map = BattleMap.NEO_MOSCOW,
                targetWaves = 5,
                weatherSequence =
                    listOf(
                        WeatherPhase.SNOW_BLIZZARD,
                        WeatherPhase.EMBER_FOG,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.SKY_FORTRESS_CARRIER,
                rewardAlloy = 900,
                architectureBadge = "FORTRESS DOME",
            ),
        )

    fun chapterForNumber(number: Int): StoryChapter? = chapters.firstOrNull { it.chapterNumber == number }

    fun chapterForMap(map: BattleMap): StoryChapter? = chapters.firstOrNull { it.map == map }
}
