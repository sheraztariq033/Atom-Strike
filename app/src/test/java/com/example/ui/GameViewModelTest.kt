package com.example.ui

import android.app.Activity
import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.CareerProfileDao
import com.example.data.DefenseShip
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.HighScoreDao
import com.example.data.HighScoreRecord
import com.example.data.RunCheckpoint
import com.example.data.RunSaveResult
import com.example.data.SiloSkin
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GamePhase
import com.example.monetization.BonusRerollOutcome
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.MonetizationFeedback
import com.example.monetization.MonetizationFeedbackChannel
import com.example.monetization.MonetizationGateway
import com.example.monetization.MonetizationUiState
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedPlacement
import com.example.monetization.ServerWalletMutationResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameViewModelTest {
    private class RecordingRepository(
        var failOnBootstrap: Boolean = false,
        private val failOnWrites: Boolean = false,
    ) : GameRepository(
            database = null,
            highScoreDao = NoOpHighScoreDao,
            careerProfileDao = NoOpCareerProfileDao,
        ) {
        val sfxWriteHistory = mutableListOf<Boolean>()
        val hapticsWriteHistory = mutableListOf<Boolean>()
        val selectedShipHistory = mutableListOf<DefenseShip>()
        val fastForwardWriteHistory = mutableListOf<Boolean>()
        val profileFlow = MutableStateFlow(CareerProfile())
        var profileCollectorCount: Int = 0
        val savedCheckpointFlow = MutableStateFlow<RunCheckpoint?>(null)
        var clearCheckpointCalls = 0
        var recordCompletedRunCalls = 0

        override val topScores: Flow<List<HighScoreRecord>> = emptyFlow()
        override val careerProfile: Flow<CareerProfile> =
            profileFlow.onStart { profileCollectorCount += 1 }
        override val savedCheckpoint: Flow<RunCheckpoint?> = savedCheckpointFlow

        override suspend fun loadValidCheckpointOnce(): RunCheckpoint? = savedCheckpointFlow.value

        override suspend fun saveCheckpoint(checkpoint: RunCheckpoint) {
            savedCheckpointFlow.value = checkpoint
        }

        override suspend fun clearCheckpoint() {
            clearCheckpointCalls++
            savedCheckpointFlow.value = null
        }

        override suspend fun selectShip(ship: DefenseShip): CareerProfile {
            selectedShipHistory.add(ship)
            val updated = profileFlow.value.copy(selectedShipName = ship.name)
            profileFlow.value = updated
            return updated
        }

        override suspend fun ensureProfileInitialized(): CareerProfile {
            if (failOnBootstrap) throw SQLiteException("Simulated bootstrap failure")
            return profileFlow.value
        }

        override suspend fun selectSkin(skin: SiloSkin) {
            if (failOnWrites) throw SQLiteException("Simulated selectSkin failure")
            profileFlow.value = profileFlow.value.copy(selectedSkinName = skin.name)
        }

        override suspend fun selectDifficulty(difficulty: DifficultyMode) {
            if (failOnWrites) throw SQLiteException("Simulated selectDifficulty failure")
            profileFlow.value = profileFlow.value.copy(selectedDifficultyName = difficulty.name)
        }

        override suspend fun selectMap(map: BattleMap) {
            if (failOnWrites) throw SQLiteException("Simulated selectMap failure")
            profileFlow.value = profileFlow.value.copy(selectedMapName = map.name)
        }

        override suspend fun setSfxEnabled(enabled: Boolean) {
            sfxWriteHistory.add(enabled)
            if (failOnWrites) throw SQLiteException("Simulated setSfxEnabled failure")
            profileFlow.value = profileFlow.value.copy(sfxEnabled = enabled)
        }

        override suspend fun setHapticsEnabled(enabled: Boolean) {
            hapticsWriteHistory.add(enabled)
            if (failOnWrites) throw SQLiteException("Simulated setHapticsEnabled failure")
            profileFlow.value = profileFlow.value.copy(hapticsEnabled = enabled)
        }

        override suspend fun setReducedMotionEnabled(enabled: Boolean) {
            if (failOnWrites) throw SQLiteException("Simulated setReducedMotionEnabled failure")
            profileFlow.value = profileFlow.value.copy(reducedMotionEnabled = enabled)
        }

        override suspend fun setJoystickControlEnabled(enabled: Boolean) {
            if (failOnWrites) throw SQLiteException("Simulated setJoystickControlEnabled failure")
            profileFlow.value = profileFlow.value.copy(joystickControlEnabled = enabled)
        }

        override suspend fun setFastForwardEnabled(enabled: Boolean) {
            fastForwardWriteHistory.add(enabled)
            if (failOnWrites) throw SQLiteException("Simulated setFastForwardEnabled failure")
            profileFlow.value = profileFlow.value.copy(fastForwardEnabled = enabled)
        }

        override suspend fun recordCompletedRun(
            score: Int,
            waveReached: Int,
            kills: Int,
            bossesDefeated: Int,
            difficulty: DifficultyMode,
            skin: SiloSkin,
            map: BattleMap,
            dailyOperationEpochDay: Long?,
        ): RunSaveResult {
            recordCompletedRunCalls++
            if (failOnWrites) throw SQLiteException("Simulated recordCompletedRun failure")
            return RunSaveResult(isNewHighScore = true, newlyUnlockedSkins = emptyList())
        }
    }

    private object NoOpHighScoreDao : HighScoreDao {
        override fun observeTopScores(): Flow<List<HighScoreRecord>> = emptyFlow()

        override fun observeScoresByDifficulty(difficulty: String): Flow<List<HighScoreRecord>> = emptyFlow()

        override suspend fun insertScore(record: HighScoreRecord): Long = 0L

        override suspend fun clearAll() = Unit
    }

    private object NoOpCareerProfileDao : CareerProfileDao {
        override fun observeProfile(): Flow<CareerProfile?> = emptyFlow()

        override suspend fun getProfileOnce(): CareerProfile? = null

        override suspend fun insertProfileIfMissing(profile: CareerProfile): Long = 0L

        override suspend fun updateSelectedSkin(skinName: String) = Unit

        override suspend fun updateSelectedDifficulty(difficultyName: String) = Unit

        override suspend fun updateSelectedMap(mapName: String) = Unit

        override suspend fun updateSfxEnabled(enabled: Boolean) = Unit

        override suspend fun updateHapticsEnabled(enabled: Boolean) = Unit

        override suspend fun updateSfxVolume(volume: Float) = Unit

        override suspend fun updateReducedFlashAndShake(enabled: Boolean) = Unit

        override suspend fun updateReducedMotionEnabled(enabled: Boolean) = Unit

        override suspend fun updateTutorialCompleted(completed: Boolean) = Unit

        override suspend fun updateJoystickControlEnabled(enabled: Boolean) = Unit

        override suspend fun updateFastForwardEnabled(enabled: Boolean) = Unit

        override suspend fun updateSelectedShip(shipName: String) = Unit

        override suspend fun updateStoryProgress(
            highestUnlocked: Int,
            completedCsv: String,
            rewardAlloy: Int,
        ) = Unit

        override suspend fun updateShipUnlock(
            alloyBalance: Int,
            unlockedShipNames: String,
        ) = Unit

        override suspend fun updateHangarUpgrades(
            alloyBalance: Int,
            hullUpgradeRank: Int,
            shieldUpgradeRank: Int,
            fireRateUpgradeRank: Int,
            turretUpgradeRank: Int,
            warheadUpgradeRank: Int,
            reactorUpgradeRank: Int,
        ) = Unit

        override suspend fun recordRunAggregates(
            score: Int,
            waveReached: Int,
            kills: Int,
            bossesDefeated: Int,
            alloyEarned: Int,
        ) = Unit

        override suspend fun resetCurrentStreak() = Unit

        override suspend fun addAlloy(alloyDelta: Int) = Unit

        override suspend fun applyStreakRewardClaim(
            alloyDelta: Int,
            currentStreak: Int,
            bestStreak: Int,
            epochDay: Long,
            unlockedBadges: String,
        ) = Unit

        override suspend fun applyContractRewardClaim(
            alloyDelta: Int,
            unlockedBadges: String,
        ) = Unit

        override suspend fun applyDailyOpsRunUpdates(
            alloyDelta: Int,
            currentStreak: Int,
            bestStreak: Int,
            lastStreakEpochDay: Long,
            completedDailyOpsDelta: Int,
            unlockedBadges: String,
        ) = Unit
    }

    @Test
    fun `rapid toggleSfx and toggleHaptics compute alternating states from optimistic profile`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            // Initial defaults are true
            assertTrue(viewModel.careerProfile.value.sfxEnabled)
            assertTrue(viewModel.careerProfile.value.hapticsEnabled)

            // Rapidly toggle SFX 3 times before coroutines execute
            viewModel.toggleSfx()
            assertFalse(viewModel.careerProfile.value.sfxEnabled)
            viewModel.toggleSfx()
            assertTrue(viewModel.careerProfile.value.sfxEnabled)
            viewModel.toggleSfx()
            assertFalse(viewModel.careerProfile.value.sfxEnabled)

            // Rapidly toggle Haptics 2 times before coroutines execute
            viewModel.toggleHaptics()
            assertFalse(viewModel.careerProfile.value.hapticsEnabled)
            viewModel.toggleHaptics()
            assertTrue(viewModel.careerProfile.value.hapticsEnabled)

            advanceUntilIdle()

            assertEquals(listOf(false, true, false), repo.sfxWriteHistory)
            assertEquals(listOf(false, true), repo.hapticsWriteHistory)
            assertFalse(viewModel.careerProfile.value.sfxEnabled)
            assertTrue(viewModel.careerProfile.value.hapticsEnabled)

            viewModel.soundEngine.release()
        }

    @Test
    fun `viewModel survives SQLiteException during bootstrap and writes without crashing`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository(failOnBootstrap = true, failOnWrites = true)
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )

            // Bootstrap fails with SQLiteException, must not crash
            advanceUntilIdle()

            // Rapid preference toggles and run-end writes fail with SQLiteException, must not crash
            viewModel.toggleSfx()
            assertFalse(viewModel.careerProfile.value.sfxEnabled)
            viewModel.toggleSfx()
            assertTrue(viewModel.careerProfile.value.sfxEnabled)

            viewModel.toggleHaptics()
            assertFalse(viewModel.careerProfile.value.hapticsEnabled)

            viewModel.equipSkin(SiloSkin.ARCTIC_AEGIS)
            assertEquals(SiloSkin.ARCTIC_AEGIS.name, viewModel.careerProfile.value.selectedSkinName)

            viewModel.selectDifficulty(DifficultyMode.HARDCORE)
            assertEquals(DifficultyMode.HARDCORE.name, viewModel.careerProfile.value.selectedDifficultyName)

            viewModel.selectMap(BattleMap.GLACIER_OUTPOST)
            assertEquals(BattleMap.GLACIER_OUTPOST.name, viewModel.careerProfile.value.selectedMapName)

            viewModel.onRunEnded(
                runId = 1L,
                score = 5000,
                wave = 4,
                kills = 30,
                bossesDefeated = 1,
                difficulty = DifficultyMode.HARDCORE,
                skin = SiloSkin.ARCTIC_AEGIS,
                map = BattleMap.GLACIER_OUTPOST,
            )

            advanceUntilIdle()

            assertEquals(listOf(false, true), repo.sfxWriteHistory)
            assertEquals(listOf(false), repo.hapticsWriteHistory)

            viewModel.soundEngine.release()
        }

    @Test
    fun `openDailyOpsFromGameOver transitions to title phase and opens Daily Ops modal`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.startGame(playRaidIntro = false)
            viewModel.openDailyOpsFromGameOver()
            advanceUntilIdle()

            assertEquals(GamePhase.TITLE, viewModel.screenRouteState.value.phase)
            assertEquals(ActiveModal.DAILY_OPS, viewModel.activeModal.value)

            viewModel.soundEngine.release()
        }

    @Test
    fun `openSettings routes modal and keeps paused simulation paused on close`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.openSettings()
            assertEquals(ActiveModal.SETTINGS, viewModel.activeModal.value)
            viewModel.closeModal()
            assertEquals(ActiveModal.NONE, viewModel.activeModal.value)

            viewModel.startGame(playRaidIntro = false)
            viewModel.simulation.drainPendingCommands()
            viewModel.togglePause()
            viewModel.simulation.drainPendingCommands()
            assertEquals(GamePhase.PAUSED, viewModel.simulation.phase)

            viewModel.openSettings()
            assertEquals(ActiveModal.SETTINGS, viewModel.activeModal.value)
            assertEquals(GamePhase.PAUSED, viewModel.simulation.phase)

            viewModel.closeModal()
            assertEquals(ActiveModal.NONE, viewModel.activeModal.value)
            assertEquals(GamePhase.PAUSED, viewModel.simulation.phase)

            viewModel.soundEngine.release()
        }

    @Test
    fun `retryBootstrap recovers after initial failure without duplicating collectors`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository(failOnBootstrap = true)
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            assertNotNull(viewModel.storageBootstrapError.value)
            assertFalse(viewModel.storageSynced.value)
            assertEquals(0, repo.profileCollectorCount)

            viewModel.dismissStorageBootstrapError()
            assertNull(viewModel.storageBootstrapError.value)

            repo.failOnBootstrap = false
            viewModel.retryBootstrap()
            advanceUntilIdle()

            assertNull(viewModel.storageBootstrapError.value)
            assertTrue(viewModel.storageSynced.value)
            assertEquals(1, repo.profileCollectorCount)

            // Retrying after success must not launch duplicate Flow collectors
            viewModel.retryBootstrap()
            advanceUntilIdle()
            assertEquals(1, repo.profileCollectorCount)

            viewModel.soundEngine.release()
        }

    @Test
    fun `graphics safe mode and dismissGraphicsError update recovery state and diagnostics`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.onCoreShaderFailure()
            assertTrue(viewModel.graphicsErrorVisible.value)

            viewModel.dismissGraphicsError()
            assertFalse(viewModel.graphicsErrorVisible.value)

            viewModel.onCoreShaderFailure()
            assertTrue(viewModel.graphicsErrorVisible.value)

            viewModel.setGraphicsSafeMode(true)
            assertTrue(viewModel.graphicsSafeMode.value)
            assertFalse(viewModel.graphicsErrorVisible.value)

            val diagnostics = viewModel.buildDiagnosticsReport()
            assertTrue(diagnostics.contains("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"))
            assertTrue(diagnostics.contains("Graphics Safe Mode: true"))

            viewModel.toggleGraphicsSafeMode()
            assertFalse(viewModel.graphicsSafeMode.value)

            viewModel.soundEngine.release()
        }

    @Test
    fun `returnToMenu from paused run preserves saved checkpoint without recording career completion`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.simulation.setTutorialCompleted(true)
            viewModel.startGame()
            viewModel.simulation.drainPendingCommands()
            listOf("score" to 18_500, "kills" to 72, "wave" to 6).forEach { (name, value) ->
                val field = viewModel.simulation::class.java.getDeclaredField(name)
                field.isAccessible = true
                field.setInt(viewModel.simulation, value)
            }
            viewModel.togglePause()
            viewModel.simulation.drainPendingCommands()
            advanceUntilIdle()
            assertEquals(GamePhase.PAUSED, viewModel.simulation.phase)
            repo.clearCheckpointCalls = 0
            repo.recordCompletedRunCalls = 0

            viewModel.returnToMenu()
            viewModel.simulation.drainPendingCommands()
            advanceUntilIdle()

            assertEquals(GamePhase.TITLE, viewModel.simulation.phase)
            assertEquals(0, repo.clearCheckpointCalls)
            assertEquals(0, repo.recordCompletedRunCalls)
            assertTrue(viewModel.savedCheckpoint.value != null)
            assertEquals(6, viewModel.savedCheckpoint.value?.wave)
            assertEquals(18_500, viewModel.savedCheckpoint.value?.score)
            assertEquals(6, repo.savedCheckpointFlow.value?.wave)

            viewModel.soundEngine.release()
        }

    @Test
    fun `openStoryCampaign opens maps modal on story tab and openMaps opens all maps tab`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.openStoryCampaign()
            assertEquals(ActiveModal.MAPS, viewModel.activeModal.value)
            assertEquals(0, viewModel.mapsInitialTab.value)

            viewModel.openMaps()
            assertEquals(ActiveModal.MAPS, viewModel.activeModal.value)
            assertEquals(3, viewModel.mapsInitialTab.value)

            viewModel.soundEngine.release()
        }

    @Test
    fun `restartCurrentRun preserves active Story Chapter at wave 1`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            viewModel.startStoryChapter(chapterNumber = 2, playRaidIntro = false)
            viewModel.simulation.drainPendingCommands()
            viewModel.simulation.step(0.05f)
            assertEquals(2, viewModel.simulation.activeStoryChapter?.chapterNumber)
            assertEquals(BattleMap.TOKYO, viewModel.hudState.value.selectedMap)

            // Pause or defeat, then Redeploy -> must restart Story Chapter 2 at wave 1
            viewModel.togglePause()
            viewModel.simulation.drainPendingCommands()
            viewModel.restartCurrentRun()
            viewModel.simulation.drainPendingCommands()
            viewModel.simulation.step(0.05f)

            assertEquals(2, viewModel.simulation.activeStoryChapter?.chapterNumber)
            assertEquals(1, viewModel.hudState.value.wave)
            assertEquals(BattleMap.TOKYO, viewModel.hudState.value.selectedMap)
            assertEquals(3, viewModel.hudState.value.storyChapterTargetWaves)

            viewModel.soundEngine.release()
        }

    private class FakeMonetizationGateway(
        initialRerolls: Int = 3,
        seedScopedFeedback: Boolean = false,
    ) : MonetizationGateway {
        private val _uiState =
            MutableStateFlow(
                MonetizationUiState(
                    initialized = true,
                    isOnline = true,
                    isSignedIn = true,
                    uid = "pilot-vm-1",
                    atomCores = 100,
                    bonusDraftRerolls = initialRerolls,
                    shopFeedback =
                        if (seedScopedFeedback) {
                            MonetizationFeedback(
                                message = "Shop error",
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RETRY,
                            )
                        } else {
                            null
                        },
                    draftRewardFeedback =
                        if (seedScopedFeedback) {
                            MonetizationFeedback(
                                message = "Draft error",
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RETRY,
                            )
                        } else {
                            null
                        },
                    debriefRewardFeedback =
                        if (seedScopedFeedback) {
                            MonetizationFeedback(
                                message = "Debrief error",
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RETRY,
                            )
                        } else {
                            null
                        },
                ),
            )
        override val uiState: StateFlow<MonetizationUiState> = _uiState.asStateFlow()

        val debriefClaimCalls = mutableListOf<String>()
        val rerollConsumeSteps = mutableListOf<Pair<String, Int>>()
        val clearedChannels = mutableListOf<MonetizationFeedbackChannel?>()

        override suspend fun initializePostFirstFrame() = Unit

        override suspend fun signInOrSyncWithGoogle(activity: Activity?): Boolean = true

        override suspend fun syncCloudEntitlements(): Boolean = true

        override suspend fun restorePurchases(): Boolean = true

        override suspend fun purchaseProduct(
            activity: Activity?,
            productId: String,
        ): PurchaseOutcome = PurchaseOutcome.Failed("Unavailable")

        override suspend fun verifyPlayPurchaseToken(
            productId: String,
            purchaseToken: String,
            orderId: String?,
            isRestore: Boolean,
        ): PurchaseOutcome = PurchaseOutcome.Failed("Unavailable")

        override suspend fun requestRewardedPlacement(
            activity: Activity?,
            placement: RewardedPlacement,
            runId: String,
            baseDebriefCores: Int,
        ): RewardOutcome = RewardOutcome.FailedClosed(placement, "Unavailable")

        override suspend fun claimRunDebriefCores(
            runId: String,
            wave: Int,
            kills: Int,
            bossesDefeated: Int,
        ): ServerWalletMutationResult {
            debriefClaimCalls.add(runId)
            val cores = (wave * 25 + kills * 2 + bossesDefeated * 60).coerceIn(25, 2500)
            _uiState.value = _uiState.value.copy(atomCores = _uiState.value.atomCores + cores)
            return ServerWalletMutationResult.Success(
                code = "DEBRIEF_CORES_CREDITED",
                message = "Credited",
                coresAwarded = cores,
            )
        }

        override suspend fun claimRemoveAdsDoubleCores(
            runId: String,
            baseDebriefCores: Int,
        ): RewardOutcome = RewardOutcome.FailedClosed(RewardedPlacement.DOUBLE_DEBRIEF_CORES, "Unavailable")

        override suspend fun consumeBonusDraftReroll(
            runId: String,
            wave: Int,
        ): BonusRerollOutcome {
            if (_uiState.value.bonusDraftRerolls <= 0) {
                return BonusRerollOutcome.FailedClosed("None left")
            }
            rerollConsumeSteps.add(runId to wave)
            val remaining = _uiState.value.bonusDraftRerolls - 1
            _uiState.value = _uiState.value.copy(bonusDraftRerolls = remaining)
            return BonusRerollOutcome.Consumed(
                remainingRerolls = remaining,
                message = "Starter Kit reroll used",
            )
        }

        override fun clearFeedback(channel: MonetizationFeedbackChannel?) {
            clearedChannels.add(channel)
            _uiState.update { state ->
                when (channel) {
                    null -> state.copy(shopFeedback = null, draftRewardFeedback = null, debriefRewardFeedback = null)
                    MonetizationFeedbackChannel.SHOP -> state.copy(shopFeedback = null)
                    MonetizationFeedbackChannel.DRAFT_REWARD -> state.copy(draftRewardFeedback = null)
                    MonetizationFeedbackChannel.DEBRIEF_REWARD -> state.copy(debriefRewardFeedback = null)
                }
            }
        }

        override fun release() = Unit
    }

    @Test
    fun `onRunEnded credits debrief cores and useBonusDraftReroll decrements rerolls and deals fresh upgrades`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val gateway = FakeMonetizationGateway(initialRerolls = 3)
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    monetizationGatewayProvider = { gateway },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            // 1. Completing a run credits base debrief Atom Cores once per runId
            viewModel.onRunEnded(
                runId = 7L,
                score = 4200,
                wave = 4,
                kills = 25,
                bossesDefeated = 1,
                difficulty = DifficultyMode.STANDARD,
                skin = SiloSkin.DESERT_VANGUARD,
                map = BattleMap.NEW_YORK,
            )
            advanceUntilIdle()

            assertEquals(1, gateway.debriefClaimCalls.size)
            assertEquals(100 + (4 * 25 + 25 * 2 + 60), viewModel.monetizationState.value.atomCores)

            // 2. Using a Starter Kit bonus draft reroll decrements count and refreshes the 3 choices
            viewModel.simulation.startNewRun()
            viewModel.simulation.drainPendingCommands()
            viewModel.simulation.enterUpgradeDraftForTest(rerolls = 0)
            val initialIds =
                viewModel.hudState.value.upgradeChoices
                    .map { it.id }
                    .toSet()

            viewModel.useBonusDraftReroll()
            advanceUntilIdle()
            viewModel.simulation.drainPendingCommands()

            assertEquals(2, viewModel.monetizationState.value.bonusDraftRerolls)
            assertEquals(1, gateway.rerollConsumeSteps.size)
            val updatedIds =
                viewModel.hudState.value.upgradeChoices
                    .map { it.id }
                    .toSet()
            assertEquals(3, updatedIds.size)
            assertNotEquals(initialIds, updatedIds)

            viewModel.soundEngine.release()
        }

    @Test
    fun `closing shop modal and changing game phases clear scoped feedback channels`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val gateway = FakeMonetizationGateway(seedScopedFeedback = true)
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { RecordingRepository() },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                    monetizationGatewayProvider = { gateway },
                )
            advanceUntilIdle()

            // Opening and closing shop clears SHOP feedback only
            viewModel.openShop()
            viewModel.closeModal()
            advanceUntilIdle()
            assertTrue(MonetizationFeedbackChannel.SHOP in gateway.clearedChannels)
            assertEquals(null, gateway.uiState.value.shopFeedback)
            assertTrue(gateway.uiState.value.draftRewardFeedback != null)
            assertTrue(gateway.uiState.value.debriefRewardFeedback != null)

            // Transitioning out of UPGRADE_DRAFT clears DRAFT_REWARD
            viewModel.onHudSnapshot(GameHudState(phase = GamePhase.UPGRADE_DRAFT))
            viewModel.onHudSnapshot(GameHudState(phase = GamePhase.PLAYING))
            assertEquals(null, gateway.uiState.value.draftRewardFeedback)
            assertTrue(gateway.uiState.value.debriefRewardFeedback != null)

            // Transitioning out of GAME_OVER clears DEBRIEF_REWARD
            viewModel.onHudSnapshot(GameHudState(phase = GamePhase.GAME_OVER))
            viewModel.onHudSnapshot(GameHudState(phase = GamePhase.TITLE))
            assertEquals(null, gateway.uiState.value.debriefRewardFeedback)

            viewModel.soundEngine.release()
        }

    private fun sampleCheckpoint(): RunCheckpoint =
        RunCheckpoint(
            map = BattleMap.TOKYO,
            skin = SiloSkin.DESERT_VANGUARD,
            difficulty = DifficultyMode.HARDCORE,
            warheadMode = WarheadMode.THERMOBARIC,
            wave = 7,
            score = 14_250,
            kills = 120,
            bossesDefeated = 1,
            hull = 90f,
            maxHull = 100f,
            shield = 80f,
            maxShield = 100f,
            empCharge = 50f,
            laserCharge = 70f,
            nukeCharge = 100f,
            upgradeStacks = emptyMap(),
            activePhase = GamePhase.PLAYING,
            pendingUpgradeChoices = emptyList(),
        )

    @Test
    fun `deploy guard queues all four run modes without clearing checkpoint or persisting ship until confirmed`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            repo.profileFlow.value =
                CareerProfile(
                    selectedMapName = BattleMap.TOKYO.name,
                    selectedShipName = DefenseShip.VANGUARD_SILO.name,
                    unlockedShipNames = "${DefenseShip.VANGUARD_SILO.name},${DefenseShip.VALKYRIE_GUNSHIP.name}",
                )
            repo.savedCheckpointFlow.value = sampleCheckpoint()

            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            assertNotNull(viewModel.savedCheckpoint.value)

            // 1. Standard deploy from Maps queues PendingRunLaunch.Standard and preserves modal + checkpoint
            viewModel.openMaps()
            viewModel.requestStartGame(playRaidIntro = true)
            assertEquals(PendingRunLaunch.Standard(map = BattleMap.TOKYO, playRaidIntro = true), viewModel.pendingRunLaunch.value)
            assertEquals(ActiveModal.MAPS, viewModel.activeModal.value)
            assertNotNull(viewModel.savedCheckpoint.value)
            assertEquals(GamePhase.TITLE, viewModel.simulation.phase)

            // Dismissing keeps Maps modal and checkpoint intact
            viewModel.dismissPendingRunLaunch()
            assertNull(viewModel.pendingRunLaunch.value)
            assertEquals(ActiveModal.MAPS, viewModel.activeModal.value)
            assertNotNull(viewModel.savedCheckpoint.value)

            // 2. Story chapter deploy queues PendingRunLaunch.StoryChapter
            viewModel.requestStartStoryChapter(chapterNumber = 2, playRaidIntro = true)
            val storyPending = viewModel.pendingRunLaunch.value as PendingRunLaunch.StoryChapter
            assertEquals(2, storyPending.chapterNumber)
            assertTrue(storyPending.playRaidIntro)
            assertEquals(ActiveModal.MAPS, viewModel.activeModal.value)
            assertNotNull(viewModel.savedCheckpoint.value)
            viewModel.dismissPendingRunLaunch()

            // 3. Daily Op deploy queues PendingRunLaunch.DailyOperation
            viewModel.openDailyOps()
            viewModel.requestLaunchDailyOperation()
            assertTrue(viewModel.pendingRunLaunch.value is PendingRunLaunch.DailyOperation)
            assertEquals(ActiveModal.DAILY_OPS, viewModel.activeModal.value)
            assertNotNull(viewModel.savedCheckpoint.value)
            viewModel.dismissPendingRunLaunch()

            // 4. Hangar ship deploy queues PendingRunLaunch.HangarShip WITHOUT persisting ship selection
            viewModel.openArmory()
            viewModel.requestDeployShip(DefenseShip.VALKYRIE_GUNSHIP)
            assertEquals(
                PendingRunLaunch.HangarShip(ship = DefenseShip.VALKYRIE_GUNSHIP, map = BattleMap.TOKYO),
                viewModel.pendingRunLaunch.value,
            )
            assertEquals(ActiveModal.ARMORY, viewModel.activeModal.value)
            assertEquals(DefenseShip.VANGUARD_SILO.name, viewModel.careerProfile.value.selectedShipName)
            assertTrue(repo.selectedShipHistory.isEmpty())
            assertEquals(0, repo.clearCheckpointCalls)

            // Confirming Hangar deploy clears checkpoint, persists ship selection, and starts run
            viewModel.confirmPendingRunLaunch()
            advanceUntilIdle()
            viewModel.simulation.drainPendingCommands()
            assertNull(viewModel.pendingRunLaunch.value)
            assertNull(viewModel.savedCheckpoint.value)
            assertEquals(ActiveModal.NONE, viewModel.activeModal.value)
            assertEquals(DefenseShip.VALKYRIE_GUNSHIP.name, viewModel.careerProfile.value.selectedShipName)
            assertEquals(listOf(DefenseShip.VALKYRIE_GUNSHIP), repo.selectedShipHistory)
            assertEquals(1, repo.clearCheckpointCalls)
            assertEquals(GamePhase.PLAYING, viewModel.simulation.phase)

            viewModel.soundEngine.release()
        }

    @Test
    fun `confirmPendingRunLaunch preserves Raid Intro for standard and story launches`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            repo.savedCheckpointFlow.value = sampleCheckpoint()

            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )
            advanceUntilIdle()

            // Confirm Standard launch with playRaidIntro = true -> enters RAID_INTRO
            viewModel.requestStartGame(playRaidIntro = true)
            viewModel.confirmPendingRunLaunch()
            advanceUntilIdle()
            viewModel.simulation.drainPendingCommands()
            assertNull(viewModel.savedCheckpoint.value)
            assertEquals(GamePhase.RAID_INTRO, viewModel.simulation.phase)

            // Skipping raid intro transitions immediately to PLAYING
            viewModel.skipRaidIntro()
            viewModel.simulation.drainPendingCommands()
            assertEquals(GamePhase.PLAYING, viewModel.simulation.phase)

            // Restore checkpoint and confirm Story Chapter launch -> enters RAID_INTRO with chapter set
            viewModel.returnToMenu()
            viewModel.simulation.drainPendingCommands()
            repo.savedCheckpointFlow.value = sampleCheckpoint()
            advanceUntilIdle()
            viewModel.requestStartStoryChapter(chapterNumber = 2, playRaidIntro = true)
            viewModel.confirmPendingRunLaunch()
            advanceUntilIdle()
            viewModel.simulation.drainPendingCommands()
            assertNull(viewModel.savedCheckpoint.value)
            assertEquals(GamePhase.RAID_INTRO, viewModel.simulation.phase)
            assertEquals(2, viewModel.hudState.value.storyChapterNumber)

            viewModel.soundEngine.release()
        }

    @Test
    fun `toggleFastForward updates profile, syncs simulation, and persists preference`() =
        runTest {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = RecordingRepository()
            val viewModel =
                GameViewModel(
                    application = app,
                    repositoryProvider = { repo },
                    ioDispatcher = dispatcher,
                    bootstrapDelayMs = 0L,
                )

            advanceUntilIdle()
            assertFalse(viewModel.careerProfile.value.fastForwardEnabled)

            viewModel.toggleFastForward()
            assertTrue(viewModel.careerProfile.value.fastForwardEnabled)
            viewModel.simulation.drainPendingCommands()
            assertTrue(viewModel.simulation.fastForwardEnabled)
            assertEquals(2.0f, viewModel.hudState.value.combatSpeedMultiplier, 0.0001f)

            viewModel.toggleFastForward()
            assertFalse(viewModel.careerProfile.value.fastForwardEnabled)
            viewModel.simulation.drainPendingCommands()
            assertFalse(viewModel.simulation.fastForwardEnabled)
            assertEquals(1.0f, viewModel.hudState.value.combatSpeedMultiplier, 0.0001f)

            advanceUntilIdle()
            assertEquals(listOf(true, false), repo.fastForwardWriteHistory)

            viewModel.soundEngine.release()
        }
}
