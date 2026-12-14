package com.example

import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.ui.filterLeaderboardScores
import com.example.ui.resolveMapBadgeLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class LeaderboardFilterTest {

    private val sampleScores = listOf(
        HighScoreRecord(
            id = 1,
            score = 148_250,
            waveReached = 14,
            kills = 218,
            bossesDefeated = 2,
            difficultyName = DifficultyMode.OVERDRIVE.name,
            skinName = SiloSkin.DESERT_VANGUARD.name,
            mapName = BattleMap.NEW_YORK.name
        ),
        HighScoreRecord(
            id = 2,
            score = 112_400,
            waveReached = 11,
            kills = 174,
            bossesDefeated = 1,
            difficultyName = DifficultyMode.HARDCORE.name,
            skinName = SiloSkin.DESERT_VANGUARD.name,
            mapName = BattleMap.NEW_YORK.name
        ),
        HighScoreRecord(
            id = 3,
            score = 98_000,
            waveReached = 10,
            kills = 140,
            bossesDefeated = 1,
            difficultyName = DifficultyMode.HARDCORE.name,
            skinName = SiloSkin.DESERT_VANGUARD.name,
            mapName = BattleMap.LONDON.name
        ),
        HighScoreRecord(
            id = 4,
            score = 75_000,
            waveReached = 9,
            kills = 120,
            bossesDefeated = 1,
            difficultyName = DifficultyMode.STANDARD.name,
            skinName = SiloSkin.DESERT_VANGUARD.name,
            mapName = "" // Legacy v1 migrated record
        )
    )

    @Test
    fun allFiltersNull_returnsAllScoresIncludingLegacy() {
        val result = filterLeaderboardScores(sampleScores, difficulty = null, map = null)
        assertEquals(listOf(1L, 2L, 3L, 4L), result.map { it.id })
    }

    @Test
    fun filterByDifficultyOnly_matchesAcrossMaps() {
        val result = filterLeaderboardScores(sampleScores, difficulty = DifficultyMode.HARDCORE, map = null)
        assertEquals(listOf(2L, 3L), result.map { it.id })
    }

    @Test
    fun filterByMapOnly_excludesLegacyAndOtherMaps() {
        val result = filterLeaderboardScores(sampleScores, difficulty = null, map = BattleMap.NEW_YORK)
        assertEquals(listOf(1L, 2L), result.map { it.id })
    }

    @Test
    fun filterByDifficultyAndMap_intersectsBothCriteria() {
        val result = filterLeaderboardScores(
            sampleScores,
            difficulty = DifficultyMode.HARDCORE,
            map = BattleMap.LONDON
        )
        assertEquals(listOf(3L), result.map { it.id })
    }

    @Test
    fun resolveMapBadgeLabel_returnsDisplayNameOrLegacyFallback() {
        assertEquals("New York · Manhattan", resolveMapBadgeLabel(BattleMap.NEW_YORK.name))
        assertEquals("London · Thames", resolveMapBadgeLabel(BattleMap.LONDON.name))
        assertEquals("Tokyo · Minato", resolveMapBadgeLabel("NEO_TOKYO"))
        assertEquals("Legacy", resolveMapBadgeLabel(""))
        assertEquals("Legacy", resolveMapBadgeLabel("REMOVED_MAP"))
    }
}
