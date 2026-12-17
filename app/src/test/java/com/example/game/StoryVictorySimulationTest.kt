package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.SiloSkin
import com.example.data.StoryCampaignCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoryVictorySimulationTest {
    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation
    private var latestHud: GameHudState? = null
    private val completedEvents = mutableListOf<Pair<Int, Int>>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine =
            ProceduralSoundEngine(context).apply {
                sfxEnabled = false
                hapticsEnabled = false
            }
        simulation = GameSimulation(soundEngine)
        simulation.setTutorialCompleted(true)
        simulation.listener =
            object : SimulationListener {
                override fun onHudSnapshot(state: GameHudState) {
                    latestHud = state
                }

                override fun onRunEnded(
                    runId: Long,
                    score: Int,
                    wave: Int,
                    kills: Int,
                    bossesDefeated: Int,
                    difficulty: DifficultyMode,
                    skin: SiloSkin,
                    map: BattleMap,
                ) = Unit

                override fun onStoryChapterCompleted(
                    chapterNumber: Int,
                    rewardAlloy: Int,
                ) {
                    completedEvents += chapterNumber to rewardAlloy
                }
            }
    }

    @After
    fun tearDown() {
        simulation.listener = null
        soundEngine.release()
    }

    private fun clearCurrentWave() {
        val pendingSpawnsField = GameSimulation::class.java.getDeclaredField("pendingSpawns")
        pendingSpawnsField.isAccessible = true
        val pendingSpawns = pendingSpawnsField.get(simulation) as ArrayDeque<*>
        pendingSpawns.clear()
        simulation.enemies.clear()
        simulation.step(0.016f)
    }

    private fun setWave(targetWave: Int) {
        val waveField = GameSimulation::class.java.getDeclaredField("wave")
        waveField.isAccessible = true
        waveField.setInt(simulation, targetWave)
    }

    @Test
    fun clearingFinalWaveOfStoryChapterEntersStoryVictoryClearsHazardsAndNotifiesOnce() {
        val chapter1 = StoryCampaignCatalog.chapterForNumber(1)!!
        simulation.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
        simulation.drainPendingCommands()
        assertEquals(GamePhase.PLAYING, simulation.phase)

        // Inject active hazards that must be cleared upon entering CHAPTER_VICTORY
        simulation.enemyShots.add(
            EnemyShot(
                x = 0f,
                y = 2f,
                z = -8f,
                targetX = 0f,
                targetY = 0f,
                targetZ = 0f,
                startX = 0f,
                startY = 2f,
                startZ = -8f,
                duration = 1f,
                damage = 10f,
                isLaserBolt = false,
            ),
        )
        simulation.meteors.add(
            MeteorStrike(
                id = 99,
                x = 0f,
                y = 25f,
                z = -10f,
                targetX = 0f,
                targetY = 0f,
                targetZ = -10f,
                startX = 0f,
                startY = 25f,
                startZ = -10f,
                duration = 2f,
            ),
        )

        setWave(chapter1.targetWaves)
        clearCurrentWave()

        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertTrue(simulation.enemyShots.isEmpty())
        assertTrue(simulation.meteors.isEmpty())
        assertFalse(simulation.orbitalLaserActive)
        assertEquals(listOf(1 to chapter1.rewardAlloy), completedEvents)

        val hud = latestHud!!
        assertEquals(GamePhase.CHAPTER_VICTORY, hud.phase)
        assertEquals(1, hud.storyChapterNumber)
        assertEquals(chapter1.codeName, hud.storyChapterCodeName)
        assertEquals(chapter1.targetWaves, hud.storyChapterTargetWaves)
        assertEquals(chapter1.rewardAlloy, hud.storyChapterRewardAlloy)
        assertTrue(hud.storyChapterFirstClear)
        assertEquals(2, hud.nextStoryChapterNumber)

        // Stepping while in CHAPTER_VICTORY pauses gameplay
        val worldTimeBefore = simulation.worldTime
        simulation.step(0.032f)
        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertEquals(worldTimeBefore, simulation.worldTime, 0.0001f)
    }

    @Test
    fun replayClearMarksStoryChapterFirstClearFalse() {
        val chapter1 = StoryCampaignCatalog.chapterForNumber(1)!!
        simulation.setCompletedStoryChapters(setOf(1))
        simulation.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
        simulation.drainPendingCommands()

        setWave(chapter1.targetWaves)
        clearCurrentWave()

        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertFalse(latestHud!!.storyChapterFirstClear)
    }

    @Test
    fun continueEndlessTransitionsToUpgradeDraftAndDoesNotRetriggerVictoryOnLaterWaves() {
        val chapter1 = StoryCampaignCatalog.chapterForNumber(1)!!
        simulation.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
        simulation.drainPendingCommands()

        setWave(chapter1.targetWaves)
        clearCurrentWave()
        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertEquals(1, completedEvents.size)

        simulation.continueEndlessFromVictory()
        simulation.drainPendingCommands()
        assertEquals(GamePhase.UPGRADE_DRAFT, simulation.phase)

        // Skip upgrade draft to enter endless wave 4
        simulation.skipUpgradeDraft()
        simulation.drainPendingCommands()
        assertEquals(GamePhase.PLAYING, simulation.phase)
        assertEquals(chapter1.targetWaves + 1, latestHud!!.wave)

        // Clearing wave 4 goes directly to UPGRADE_DRAFT without re-triggering CHAPTER_VICTORY
        clearCurrentWave()
        assertEquals(GamePhase.UPGRADE_DRAFT, simulation.phase)
        assertEquals(1, completedEvents.size)
    }

    @Test
    fun startNextStoryChapterLaunchesChapter2AndIsNoOpOnChapter6() {
        val chapter1 = StoryCampaignCatalog.chapterForNumber(1)!!
        simulation.startStoryChapter(chapterNumber = 1, playRaidIntro = false)
        simulation.drainPendingCommands()

        setWave(chapter1.targetWaves)
        clearCurrentWave()
        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)

        simulation.startNextStoryChapter(playRaidIntro = false)
        simulation.drainPendingCommands()
        assertEquals(GamePhase.PLAYING, simulation.phase)
        assertEquals(2, simulation.activeStoryChapter?.chapterNumber)
        assertEquals(BattleMap.TOKYO, simulation.selectedMap)
        assertEquals(1, latestHud!!.wave)

        // Chapter 6 has no next chapter
        val chapter6 = StoryCampaignCatalog.chapterForNumber(6)!!
        simulation.startStoryChapter(chapterNumber = 6, playRaidIntro = false)
        simulation.drainPendingCommands()
        setWave(chapter6.targetWaves)
        clearCurrentWave()
        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertNull(latestHud!!.nextStoryChapterNumber)

        simulation.startNextStoryChapter(playRaidIntro = false)
        simulation.drainPendingCommands()
        assertEquals(GamePhase.CHAPTER_VICTORY, simulation.phase)
        assertEquals(6, simulation.activeStoryChapter?.chapterNumber)
    }
}
