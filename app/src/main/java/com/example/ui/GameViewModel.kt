package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ProceduralSoundEngine
import com.example.audio.SoundEffect
import com.example.data.AtomStrikeDatabase
import com.example.data.BattleMap
import com.example.data.CareerProfile
import com.example.data.DifficultyMode
import com.example.data.GameRepository
import com.example.data.HighScoreRecord
import com.example.data.SiloSkin
import com.example.data.SuperweaponType
import com.example.data.UpgradeDefinition
import com.example.data.WarheadMode
import com.example.game.GameHudState
import com.example.game.GameSimulation
import com.example.game.SimulationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ActiveModal {
    NONE,
    MAPS,
    ARMORY,
    CODEX,
    LEADERBOARD
}

class GameViewModel(application: Application) : AndroidViewModel(application), SimulationListener {

    val soundEngine = ProceduralSoundEngine(application)
    val simulation = GameSimulation(soundEngine)

    private val database = AtomStrikeDatabase.getInstance(application)
    private val repository = GameRepository(database.highScoreDao(), database.careerProfileDao())

    private val _hudState = MutableStateFlow(GameHudState())
    val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _activeModal = MutableStateFlow(ActiveModal.NONE)
    val activeModal: StateFlow<ActiveModal> = _activeModal.asStateFlow()

    val careerProfile: StateFlow<CareerProfile> = repository.careerProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CareerProfile())

    val topScores: StateFlow<List<HighScoreRecord>> = repository.topScores
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        simulation.listener = this
        viewModelScope.launch {
            val initial = repository.ensureProfileInitialized()
            syncProfileToEngine(initial)
            repository.careerProfile.collect { profile ->
                syncProfileToEngine(profile)
            }
        }
    }

    private fun syncProfileToEngine(profile: CareerProfile) {
        val skin = SiloSkin.entries.firstOrNull { it.name == profile.selectedSkinName } ?: SiloSkin.DESERT_VANGUARD
        val diff = DifficultyMode.entries.firstOrNull { it.name == profile.selectedDifficultyName } ?: DifficultyMode.STANDARD
        soundEngine.sfxEnabled = profile.sfxEnabled
        soundEngine.hapticsEnabled = profile.hapticsEnabled
        simulation.setSkin(skin)
        simulation.setDifficulty(diff)
    }

    override fun onHudSnapshot(state: GameHudState) {
        _hudState.value = state
    }

    override fun onRunEnded(
        score: Int,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
        difficulty: DifficultyMode,
        skin: SiloSkin
    ) {
        viewModelScope.launch {
            val result = repository.recordCompletedRun(
                score = score,
                waveReached = wave,
                kills = kills,
                bossesDefeated = bossesDefeated,
                difficulty = difficulty,
                skin = skin
            )
            simulation.markRunSaveResult(result.isNewHighScore, result.newlyUnlockedSkins)
        }
    }

    fun startGame() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.7f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        simulation.startNewRun()
    }

    fun openMaps() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.MAPS
    }

    fun openArmory() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.ARMORY
    }

    fun openCodex() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.CODEX
    }

    fun openLeaderboard() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.65f, 0.03f)
        _activeModal.value = ActiveModal.LEADERBOARD
    }

    fun selectMap(map: BattleMap) {
        simulation.selectMap(map)
    }

    fun closeModal() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.03f)
        _activeModal.value = ActiveModal.NONE
        // Restore persisted skin in case user previewed a locked skin
        val profile = careerProfile.value
        val savedSkin = SiloSkin.entries.firstOrNull { it.name == profile.selectedSkinName } ?: SiloSkin.DESERT_VANGUARD
        simulation.setSkin(savedSkin)
    }

    fun previewSkinLive(skin: SiloSkin) {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.04f)
        simulation.setSkin(skin)
    }

    fun equipSkin(skin: SiloSkin) {
        soundEngine.play(SoundEffect.UPGRADE_CHIME, 0.7f, 0.03f)
        simulation.setSkin(skin)
        viewModelScope.launch {
            repository.selectSkin(skin)
        }
    }

    fun selectDifficulty(mode: DifficultyMode) {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.04f)
        simulation.setDifficulty(mode)
        viewModelScope.launch {
            repository.selectDifficulty(mode)
        }
    }

    fun toggleSfx() {
        val next = !careerProfile.value.sfxEnabled
        soundEngine.sfxEnabled = next
        if (next) soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.02f)
        viewModelScope.launch {
            repository.setSfxEnabled(next)
        }
    }

    fun toggleHaptics() {
        val next = !careerProfile.value.hapticsEnabled
        soundEngine.hapticsEnabled = next
        viewModelScope.launch {
            repository.setHapticsEnabled(next)
        }
    }

    fun togglePause() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.55f, 0.02f)
        simulation.togglePause()
    }

    fun pauseIfPlaying() {
        simulation.setPaused(true)
    }

    fun returnToMenu() {
        soundEngine.play(SoundEffect.UI_CLICK, 0.6f, 0.02f)
        _activeModal.value = ActiveModal.NONE
        simulation.returnToTitle()
    }

    fun pickUpgrade(upgrade: UpgradeDefinition) {
        simulation.selectUpgrade(upgrade)
    }

    fun fireSuperweapon(type: SuperweaponType) {
        simulation.activateSuperweapon(type)
    }

    fun selectWarhead(mode: WarheadMode) {
        simulation.selectWarheadMode(mode)
    }

    override fun onCleared() {
        super.onCleared()
        simulation.listener = null
        soundEngine.release()
    }
}
