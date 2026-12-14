package com.example.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.SiloSkin
import com.example.data.UpgradeCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpgradeDraftSimulationTest {

    private lateinit var soundEngine: ProceduralSoundEngine
    private lateinit var simulation: GameSimulation
    private var latestHud: GameHudState = GameHudState()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        soundEngine = ProceduralSoundEngine(context).apply {
            sfxEnabled = false
            hapticsEnabled = false
        }
        simulation = GameSimulation(soundEngine)
        simulation.listener = object : SimulationListener {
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
                map: BattleMap
            ) = Unit
        }
        simulation.startNewRun()
        simulation.drainPendingCommands()
    }

    @After
    fun tearDown() {
        simulation.listener = null
        soundEngine.release()
    }

    @Test
    fun openUpgradeDraft_resetsRerollToOne_andEnablesReroll() {
        simulation.openUpgradeDraft()

        assertEquals(GamePhase.UPGRADE_DRAFT, latestHud.phase)
        assertEquals(3, latestHud.upgradeChoices.size)
        assertEquals(1, latestHud.draftRerollsRemaining)
        assertTrue(latestHud.canRerollDraft)
    }

    @Test
    fun rerollUpgradeDraft_decrementsCounter_disablesFurtherRerolls_andAvoidsDuplicates() {
        simulation.openUpgradeDraft()
        val initialIds = latestHud.upgradeChoices.map { it.id }.toSet()

        simulation.rerollUpgradeDraft()
        simulation.drainPendingCommands()

        assertEquals(GamePhase.UPGRADE_DRAFT, latestHud.phase)
        assertEquals(0, latestHud.draftRerollsRemaining)
        assertFalse(latestHud.canRerollDraft)
        assertEquals(3, latestHud.upgradeChoices.size)

        val rerolledIds = latestHud.upgradeChoices.map { it.id }.toSet()
        assertEquals(3, rerolledIds.size)
        assertTrue(
            "Expected rerolled cards ($rerolledIds) to avoid previous draw ($initialIds)",
            rerolledIds.intersect(initialIds).isEmpty()
        )

        // Calling reroll again should be a no-op
        val choicesBeforeSecondAttempt = latestHud.upgradeChoices
        simulation.rerollUpgradeDraft()
        simulation.drainPendingCommands()
        assertEquals(0, latestHud.draftRerollsRemaining)
        assertEquals(choicesBeforeSecondAttempt, latestHud.upgradeChoices)
    }

    @Test
    fun rerollUpgradeDraft_prefersFreshCardsWhenFourEligibleRemain() {
        // Max out all but 4 upgrades
        UpgradeCatalog.all.drop(4).forEach { def ->
            simulation.setUpgradeStackForTest(def.id, def.maxStacks)
        }

        simulation.openUpgradeDraft()
        assertTrue(latestHud.canRerollDraft)
        val initialIds = latestHud.upgradeChoices.map { it.id }.toSet()
        val remainingFourthId = UpgradeCatalog.all.take(4).map { it.id }.first { it !in initialIds }

        simulation.rerollUpgradeDraft()
        simulation.drainPendingCommands()

        assertEquals(0, latestHud.draftRerollsRemaining)
        assertFalse(latestHud.canRerollDraft)
        val rerolledIds = latestHud.upgradeChoices.map { it.id }.toSet()
        assertEquals(3, rerolledIds.size)
        assertTrue(
            "Expected the unshown eligible upgrade ($remainingFourthId) to appear on reroll",
            remainingFourthId in rerolledIds
        )
    }

    @Test
    fun canRerollDraft_isFalseWhenThreeOrFewerEligibleRemain() {
        // Max out all but 3 upgrades
        UpgradeCatalog.all.drop(3).forEach { def ->
            simulation.setUpgradeStackForTest(def.id, def.maxStacks)
        }

        simulation.openUpgradeDraft()

        assertEquals(GamePhase.UPGRADE_DRAFT, latestHud.phase)
        assertEquals(3, latestHud.upgradeChoices.size)
        assertEquals(1, latestHud.draftRerollsRemaining)
        assertFalse(latestHud.canRerollDraft)

        val choicesBefore = latestHud.upgradeChoices
        simulation.rerollUpgradeDraft()
        simulation.drainPendingCommands()

        // No-op when eligible pool <= 3
        assertEquals(1, latestHud.draftRerollsRemaining)
        assertEquals(choicesBefore, latestHud.upgradeChoices)
    }

    @Test
    fun skipUpgradeDraft_restoresFifteenPercentShield_andStartsNextWave() {
        val maxShield = latestHud.maxShield
        simulation.setShieldForTest(maxShield * 0.50f)
        simulation.openUpgradeDraft()
        assertEquals(1, latestHud.wave)

        simulation.skipUpgradeDraft()
        simulation.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, latestHud.phase)
        assertEquals(2, latestHud.wave)
        assertTrue(latestHud.upgradeChoices.isEmpty())
        assertEquals(0, latestHud.draftRerollsRemaining)
        assertFalse(latestHud.canRerollDraft)
        assertEquals(maxShield * 0.65f, latestHud.shield, 0.01f)
    }

    @Test
    fun skipUpgradeDraft_capsShieldAtMaxShield() {
        val maxShield = latestHud.maxShield
        simulation.setShieldForTest(maxShield * 0.95f)
        simulation.openUpgradeDraft()

        simulation.skipUpgradeDraft()
        simulation.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, latestHud.phase)
        assertEquals(maxShield, latestHud.shield, 0.01f)
    }

    @Test
    fun rerollAndSkip_areNoOpsOutsideUpgradeDraftPhase() {
        val initialWave = latestHud.wave
        val maxShield = latestHud.maxShield
        simulation.setShieldForTest(maxShield * 0.40f)

        simulation.rerollUpgradeDraft()
        simulation.skipUpgradeDraft()
        simulation.drainPendingCommands()

        assertEquals(GamePhase.PLAYING, latestHud.phase)
        assertEquals(initialWave, latestHud.wave)
        assertEquals(maxShield * 0.40f, latestHud.shield, 0.01f)
    }
}
