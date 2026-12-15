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
                subtitle = "Art Deco Skyline · Suspension Bridge",
                map = BattleMap.NEW_YORK,
                targetWaves = 3,
                weatherSequence =
                    listOf(
                        WeatherPhase.DAWN_MIST,
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.CRIMSON_DUSK,
                    ),
                featuredEnemy = EnemyArchetype.CYBORG_TROOPER,
                rewardAlloy = 250,
                architectureBadge = "ART DECO",
            ),
            StoryChapter(
                chapterNumber = 2,
                codeName = "NEON MONORAIL",
                subtitle = "Pagoda Megatowers · Elevated Viaduct",
                map = BattleMap.TOKYO,
                targetWaves = 3,
                weatherSequence =
                    listOf(
                        WeatherPhase.CRIMSON_DUSK,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.CYBORG_BERSERKER,
                rewardAlloy = 350,
                architectureBadge = "CYBER PAGODA",
            ),
            StoryChapter(
                chapterNumber = 3,
                codeName = "THAMES IRONCLAD",
                subtitle = "Gothic Spires · Twin-Tower Bridge",
                map = BattleMap.LONDON,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.DAWN_MIST,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.CYBORG_SHIELD_GUARD,
                rewardAlloy = 450,
                architectureBadge = "NEO-GOTHIC",
            ),
            StoryChapter(
                chapterNumber = 4,
                codeName = "SEINE RADIANCE",
                subtitle = "Haussmann Domes · Triple-Arch Bridge",
                map = BattleMap.PARIS,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.CRIMSON_DUSK,
                        WeatherPhase.RAIN_STORM,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.HOVER_DRONE,
                rewardAlloy = 550,
                architectureBadge = "HAUSSMANN",
            ),
            StoryChapter(
                chapterNumber = 5,
                codeName = "SOLAR CITADEL",
                subtitle = "Great Pyramid · Sandstone Aqueduct",
                map = BattleMap.CAIRO,
                targetWaves = 4,
                weatherSequence =
                    listOf(
                        WeatherPhase.CANYON_NOON,
                        WeatherPhase.SANDSTORM,
                        WeatherPhase.CRIMSON_DUSK,
                    ),
                featuredEnemy = EnemyArchetype.MORTAR,
                rewardAlloy = 650,
                architectureBadge = "PYRAMIDAL",
            ),
            StoryChapter(
                chapterNumber = 6,
                codeName = "IRON WINTER",
                subtitle = "Onion-Domed Fortress · Armored Rail",
                map = BattleMap.NEO_MOSCOW,
                targetWaves = 5,
                weatherSequence =
                    listOf(
                        WeatherPhase.SNOW_BLIZZARD,
                        WeatherPhase.EMBER_FOG,
                        WeatherPhase.TACTICAL_NIGHT,
                    ),
                featuredEnemy = EnemyArchetype.COLOSSUS,
                rewardAlloy = 900,
                architectureBadge = "FORTRESS DOME",
            ),
        )

    fun chapterForNumber(number: Int): StoryChapter? = chapters.firstOrNull { it.chapterNumber == number }

    fun chapterForMap(map: BattleMap): StoryChapter? = chapters.firstOrNull { it.map == map }
}
