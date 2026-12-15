package com.example

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.ProceduralSoundEngine
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.DifficultyMode
import com.example.data.SiloSkin
import com.example.game.DefeatSource
import com.example.game.EnemyShot
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.game.GameSimulation
import com.example.game.SimulationListener
import com.example.monetization.FakeMonetizationGateway
import com.example.monetization.RewardedAdPlacement
import com.example.monetization.ShopProduct
import com.example.ui.ActiveModal
import com.example.ui.GameViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonetizationAndSimulationTest {

    private data class SimulationHarness(
        val simulation: GameSimulation,
        val soundEngine: ProceduralSoundEngine,
        val latestHud: () -> GameHudState
    )

    private fun createSimulation(): SimulationHarness {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val soundEngine = ProceduralSoundEngine(context)
        val sim = GameSimulation(soundEngine)
        var latestHud = GameHudState()
        sim.listener = object : SimulationListener {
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
        return SimulationHarness(sim, soundEngine) { latestHud }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!condition()) {
                delay(20L)
            }
        }
    }

    @Test
    fun secondWindRevive_worksOncePerRun_restoresHalfHull_andClearsProjectiles() {
        val (sim, soundEngine, latestHud) = createSimulation()
        try {
            sim.startNewRun()
            sim.drainPendingCommands()

            // Queue incoming enemy projectile and force silo destruction
            sim.enemyShots.add(
                EnemyShot(
                    x = 0f, y = 2f, z = 4f,
                    targetX = 0f, targetY = 2f, targetZ = 16f,
                    startX = 0f, startY = 2f, startZ = -10f,
                    duration = 1f,
                    damage = 500f,
                    isLaserBolt = false,
                    source = DefeatSource.MORTAR,
                    elapsed = 0.99f
                )
            )
            // Step enough to trigger lethal impact
            sim.step(0.05f)
            assertEquals(GamePhase.GAME_OVER, latestHud().phase)
            assertTrue(latestHud().canUseSecondWind)
            assertFalse(latestHud().secondWindUsed)

            // Add another enemy shot to confirm revive clears active shots
            sim.enemyShots.add(
                EnemyShot(
                    x = 2f, y = 2f, z = 8f,
                    targetX = 0f, targetY = 2f, targetZ = 16f,
                    startX = 2f, startY = 2f, startZ = -6f,
                    duration = 1f,
                    damage = 15f,
                    isLaserBolt = true,
                    source = DefeatSource.VIPER,
                    elapsed = 0.2f
                )
            )

            sim.reviveSecondWind()
            sim.drainPendingCommands()

            val revivedHud = latestHud()
            assertEquals(GamePhase.PLAYING, revivedHud.phase)
            assertEquals(revivedHud.maxHull * 0.5f, revivedHud.hull, 0.01f)
            assertTrue(sim.enemyShots.isEmpty())
            assertTrue(revivedHud.secondWindUsed)
            assertFalse(revivedHud.canUseSecondWind)

            // Force second defeat: Second Wind must NOT be available again in the same run
            sim.enemyShots.add(
                EnemyShot(
                    x = 0f, y = 2f, z = 14f,
                    targetX = 0f, targetY = 2f, targetZ = 16f,
                    startX = 0f, startY = 2f, startZ = -10f,
                    duration = 1f,
                    damage = 500f,
                    isLaserBolt = false,
                    source = DefeatSource.MORTAR,
                    elapsed = 0.99f
                )
            )
            sim.step(0.05f)
            assertEquals(GamePhase.GAME_OVER, latestHud().phase)
            assertFalse(latestHud().canUseSecondWind)

            sim.reviveSecondWind()
            sim.drainPendingCommands()
            assertEquals(GamePhase.GAME_OVER, latestHud().phase)
        } finally {
            soundEngine.release()
        }
    }

    @Test
    fun rewardedDraftReroll_enablesAfterFreeRerollSpent_andWorksOncePerWave() {
        val (sim, soundEngine, latestHud) = createSimulation()
        try {
            sim.startNewRun()
            sim.drainPendingCommands()
            sim.openUpgradeDraft()

            // Initially 1 free reroll available, rewarded reroll not yet needed
            assertTrue(latestHud().canRerollDraft)
            assertFalse(latestHud().canUseRewardedDraftReroll)

            // Spend free reroll
            sim.rerollUpgradeDraft()
            sim.drainPendingCommands()
            val afterFreeReroll = latestHud()
            assertFalse(afterFreeReroll.canRerollDraft)
            assertTrue(afterFreeReroll.canUseRewardedDraftReroll)
            val beforeRewardedIds = afterFreeReroll.upgradeChoices.map { it.id }

            // Execute rewarded reroll -> draws 3 fresh cards and disables further rewarded rerolls this wave
            sim.rewardedRerollUpgradeDraft()
            sim.drainPendingCommands()
            val afterRewarded = latestHud()
            assertEquals(3, afterRewarded.upgradeChoices.size)
            assertNotEquals(beforeRewardedIds, afterRewarded.upgradeChoices.map { it.id })
            assertFalse(afterRewarded.canUseRewardedDraftReroll)
            assertTrue(afterRewarded.rewardedDraftRerollUsed)

            // Second rewarded reroll attempt in same wave is ignored
            val lockedIds = afterRewarded.upgradeChoices.map { it.id }
            sim.rewardedRerollUpgradeDraft()
            sim.drainPendingCommands()
            assertEquals(lockedIds, latestHud().upgradeChoices.map { it.id })

            // Next wave draft resets rewarded reroll flag
            sim.openUpgradeDraft()
            sim.rerollUpgradeDraft()
            sim.drainPendingCommands()
            assertTrue(latestHud().canUseRewardedDraftReroll)
        } finally {
            soundEngine.release()
        }
    }

    private fun createViewModel(
        app: Application,
        fakeGateway: FakeMonetizationGateway
    ): Triple<GameViewModel, ViewModelStore, AtomStrikeDatabase> {
        val db = Room.inMemoryDatabaseBuilder(app, AtomStrikeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        val provider = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return GameViewModel(app, fakeGateway, db) as T
                }
            }
        )
        return Triple(provider[GameViewModel::class.java], store, db)
    }

    @Test
    fun viewModelWithFakeGateway_opensShop_grantsPurchases_andBypassesAdsWithRemoveAds() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeGateway = FakeMonetizationGateway(initialOnline = true, initialAdsReady = true)
        val (vm, store, db) = createViewModel(app, fakeGateway)
        try {
            awaitCondition { fakeGateway.initializeCallCount == 1 }
            assertEquals(1, fakeGateway.initializeCallCount)

            // Open Shop modal
            vm.openShop()
            assertEquals(ActiveModal.SHOP, vm.activeModal.value)

            // Purchase Starter Bundle -> grants 2,500 cores + Obsidian Stealth + claimed flag
            val initialCores = vm.careerProfile.value.atomCoresBalance
            vm.purchaseProduct(activity = null, product = ShopProduct.STARTER_BUNDLE)
            awaitCondition { vm.careerProfile.value.starterBundleClaimed }
            assertEquals(initialCores + 2500, vm.careerProfile.value.atomCoresBalance)
            assertTrue(vm.careerProfile.value.starterBundleClaimed)
            assertTrue(vm.careerProfile.value.isSkinOwned(SiloSkin.OBSIDIAN_STEALTH))

            // Purchase Remove Ads Pass -> sets removeAdsOwned
            vm.purchaseProduct(activity = null, product = ShopProduct.REMOVE_ADS)
            awaitCondition { vm.careerProfile.value.removeAdsOwned }
            assertTrue(vm.careerProfile.value.removeAdsOwned)

            // Reconcile on resume increments gateway counter without double-granting cores
            val coresBeforeRestore = vm.careerProfile.value.atomCoresBalance
            vm.onResumeReconcilePurchases()
            delay(150L)
            assertTrue(fakeGateway.reconcileCallCount >= 1)
            assertEquals(coresBeforeRestore, vm.careerProfile.value.atomCoresBalance)

            // With Remove Ads owned, rewarded draft reroll claims directly without video ad playback
            vm.simulation.startNewRun()
            vm.simulation.drainPendingCommands()
            vm.simulation.openUpgradeDraft()
            vm.simulation.rerollUpgradeDraft()
            vm.simulation.drainPendingCommands()
            assertTrue(vm.hudState.value.canUseRewardedDraftReroll)

            vm.requestRewardedDraftReroll(activity = null)
            vm.simulation.drainPendingCommands()
            assertTrue(fakeGateway.shownAdPlacements.isEmpty())
            assertTrue(vm.hudState.value.rewardedDraftRerollUsed)
        } finally {
            store.clear()
            db.close()
        }
    }

    @Test
    fun viewModelWithFakeGateway_playsRewardedAdWhenRemoveAdsNotOwned() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeGateway = FakeMonetizationGateway(initialOnline = true, initialAdsReady = true)
        val (vm, store, db) = createViewModel(app, fakeGateway)
        try {
            awaitCondition { fakeGateway.initializeCallCount == 1 }

            vm.simulation.startNewRun()
            vm.simulation.drainPendingCommands()
            vm.simulation.openUpgradeDraft()
            vm.simulation.rerollUpgradeDraft()
            vm.simulation.drainPendingCommands()

            assertFalse(vm.careerProfile.value.removeAdsOwned)
            vm.requestRewardedDraftReroll(activity = null)
            awaitCondition { fakeGateway.shownAdPlacements.isNotEmpty() }
            vm.simulation.drainPendingCommands()
            assertEquals(listOf(RewardedAdPlacement.DRAFT_REROLL), fakeGateway.shownAdPlacements)
            assertTrue(vm.hudState.value.rewardedDraftRerollUsed)
        } finally {
            store.clear()
            db.close()
        }
    }
}
