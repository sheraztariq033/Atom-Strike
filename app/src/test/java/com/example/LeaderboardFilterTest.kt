package com.example

import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.ui.resolveBattleMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeaderboardFilterTest {
    @Test
    fun resolveBattleMap_returnsMatchingMapOrNullForLegacy() {
        assertEquals(BattleMap.NEO_TOKYO, resolveBattleMap(BattleMap.NEO_TOKYO.name))
        assertEquals(BattleMap.IRON_METROPOLIS, resolveBattleMap(BattleMap.IRON_METROPOLIS.name))
        assertEquals(BattleMap.SOLAR_CITADEL, resolveBattleMap(BattleMap.SOLAR_CITADEL.name))
        assertEquals(BattleMap.EMERALD_WASTELAND, resolveBattleMap(BattleMap.EMERALD_WASTELAND.name))
        assertNull(resolveBattleMap(""))
        assertNull(resolveBattleMap("REMOVED_MAP"))
    }

    @Test
    fun highScoreRecord_defaultsMapNameToEmptyForLegacyRows() {
        val record =
            HighScoreRecord(
                score = 50_000,
                waveReached = 8,
                kills = 110,
                bossesDefeated = 1,
                difficultyName = DifficultyMode.STANDARD.name,
                skinName = SiloSkin.DESERT_VANGUARD.name,
            )
        assertEquals("", record.mapName)
        assertNull(resolveBattleMap(record.mapName))
    }
}
