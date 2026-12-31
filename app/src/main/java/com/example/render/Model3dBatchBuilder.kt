package com.example.render

import com.example.data.DefenseShip
import com.example.data.EnemyArchetype
import com.example.data.SettlementCombatBonuses
import com.example.data.SiloSkin
import com.example.game.ClothChainState
import com.example.game.EnemyUnit
import com.example.game.MissileProjectile
import com.example.game.MocapRigProfile
import com.example.game.MocapRigState
import com.example.game.ModularBaseState
import com.example.game.PhysicsDebrisFragment
import com.example.game.TerrainHeightfield
import com.example.game.WarheadKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Instanced 3D model batch builder backed by real bundled Wavefront `.obj` models
 * ([ModelAssetId]) rather than primitive boxes.
 *
 * Collects per-instance PBR transforms (`mat4 + albedo + emissive + material`, 25 floats)
 * into direct native [FloatBuffer] buckets keyed by [ModelAssetId], enabling 1 instanced
 * GPU draw call per active 3D model asset in both the shadow depth pass and main PBR pass.
 */
class Model3dBatchBuilder(
    initialBucketCapacity: Int = INITIAL_BUCKET_CAPACITY,
) {
    class ModelBucket(
        val assetId: ModelAssetId,
        val useMechTexture: Boolean,
        initialCapacity: Int,
    ) {
        var capacity: Int = initialCapacity.coerceAtLeast(1)
            private set

        var instanceCount: Int = 0
            private set

        var buffer: FloatBuffer = allocateDirectFloatBuffer(capacity * INSTANCE_FLOATS)
            private set

        fun reset() {
            instanceCount = 0
            buffer.clear()
        }

        fun finish() {
            buffer.flip()
        }

        fun append(
            modelMatrix: FloatArray,
            ar: Float,
            ag: Float,
            ab: Float,
            er: Float,
            eg: Float,
            eb: Float,
            metallic: Float,
            roughness: Float,
            texMix: Float,
        ) {
            val nextCount = instanceCount + 1
            if (nextCount > capacity) {
                growCapacity(nextCount)
            }
            val buf = buffer
            buf.put(modelMatrix, 0, 16)
            buf.put(ar)
            buf.put(ag)
            buf.put(ab)
            buf.put(er)
            buf.put(eg)
            buf.put(eb)
            buf.put(metallic)
            buf.put(roughness)
            buf.put(texMix)
            instanceCount = nextCount
        }

        private fun growCapacity(minCapacity: Int) {
            var newCap = capacity.coerceAtLeast(INITIAL_BUCKET_CAPACITY)
            while (newCap < minCapacity) newCap *= 2
            val writtenFloats = instanceCount * INSTANCE_FLOATS
            val newBuf = allocateDirectFloatBuffer(newCap * INSTANCE_FLOATS)
            if (writtenFloats > 0) {
                val oldBuf = buffer
                oldBuf.flip()
                newBuf.put(oldBuf)
            }
            buffer = newBuf
            capacity = newCap
        }
    }

    private val buckets: Array<ModelBucket> =
        Array(MODEL_COUNT) { idx ->
            val asset = ModelAssetId.entries[idx]
            val useMechTex = asset.name.startsWith("ENEMY_")
            ModelBucket(asset, useMechTex, initialBucketCapacity)
        }

    private val modelMatrix = FloatArray(16)

    fun bucketAt(index: Int): ModelBucket = buckets[index]

    fun bucketFor(assetId: ModelAssetId): ModelBucket = buckets[assetId.ordinal]

    fun reset() {
        for (i in 0 until MODEL_COUNT) buckets[i].reset()
    }

    fun finish() {
        for (i in 0 until MODEL_COUNT) buckets[i].finish()
    }

    fun totalInstanceCount(): Int {
        var total = 0
        for (i in 0 until MODEL_COUNT) total += buckets[i].instanceCount
        return total
    }

    fun nonEmptyBucketCount(): Int {
        var count = 0
        for (i in 0 until MODEL_COUNT) {
            if (buckets[i].instanceCount > 0) count++
        }
        return count
    }

    fun collectFrame(
        selectedShip: DefenseShip,
        selectedSkin: SiloSkin,
        modularBaseState: ModularBaseState,
        siloRecoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
        worldTime: Float,
        enemies: List<EnemyUnit>,
        missiles: List<MissileProjectile>,
        debrisFragments: List<PhysicsDebrisFragment>,
        settlementBonuses: SettlementCombatBonuses = SettlementCombatBonuses(),
        clothChains: List<ClothChainState> = emptyList(),
    ) {
        reset()
        collectStronghold(
            selectedShip = selectedShip,
            skin = selectedSkin,
            mod = modularBaseState,
            recoil = siloRecoil,
            leftTurretYaw = leftTurretYaw,
            rightTurretYaw = rightTurretYaw,
            worldTime = worldTime,
            bonuses = settlementBonuses,
        )
        for (i in enemies.indices) {
            collectEnemy(enemies[i], worldTime)
        }
        for (i in missiles.indices) {
            collectMissile(missiles[i])
        }
        for (i in debrisFragments.indices) {
            collectDebrisFragment(debrisFragments[i])
        }
        for (i in clothChains.indices) {
            collectClothChain(clothChains[i])
        }
        finish()
    }

    private fun collectStronghold(
        selectedShip: DefenseShip,
        skin: SiloSkin,
        mod: ModularBaseState,
        recoil: Float,
        leftTurretYaw: Float,
        rightTurretYaw: Float,
        worldTime: Float,
        bonuses: SettlementCombatBonuses,
    ) {
        val sx = TerrainHeightfield.SILO_X
        val sz = TerrainHeightfield.SILO_Z
        val shipScale =
            when (selectedShip) {
                DefenseShip.VANGUARD_SILO -> 1.0f
                DefenseShip.VALKYRIE_GUNSHIP -> 1.08f
                DefenseShip.AEGIS_CRUISER -> 1.15f
                DefenseShip.TITAN_DREADNOUGHT -> 1.24f
            }
        val recoilDrop = recoil * 0.28f
        val pulse = mod.upgradePulse.coerceIn(0f, 1f)

        // Central fortified octagonal command bastion
        setTransform(
            sx,
            1.65f - recoilDrop,
            sz,
            0f,
            4.8f * shipScale,
            3.6f * shipScale,
            4.8f * shipScale,
        )
        emit(
            ModelAssetId.STRONGHOLD_BASTION,
            skin.armorR,
            skin.armorG,
            skin.armorB,
            skin.trimR * (0.12f + pulse * 0.8f),
            skin.trimG * (0.12f + pulse * 0.8f),
            skin.trimB * (0.12f + pulse * 0.8f),
            skin.metallic,
            skin.roughness,
            0.94f,
        )

        // Dual articulated CIWS/railgun turrets
        val leftYawDeg = leftTurretYaw * RAD_TO_DEG
        val rightYawDeg = rightTurretYaw * RAD_TO_DEG
        setTransform(sx - 2.65f * shipScale, 1.55f, sz + 0.6f, leftYawDeg, 1.85f, 1.65f, 1.85f)
        emit(
            ModelAssetId.STRONGHOLD_TURRET,
            skin.armorR * 0.88f,
            skin.armorG * 0.90f,
            skin.armorB * 0.96f,
            skin.trimR * 0.25f,
            skin.trimG * 0.25f,
            skin.trimB * 0.25f,
            0.90f,
            0.24f,
            0.88f,
        )
        setTransform(sx + 2.65f * shipScale, 1.55f, sz + 0.6f, rightYawDeg, 1.85f, 1.65f, 1.85f)
        emit(
            ModelAssetId.STRONGHOLD_TURRET,
            skin.armorR * 0.88f,
            skin.armorG * 0.90f,
            skin.armorB * 0.96f,
            skin.trimR * 0.25f,
            skin.trimG * 0.25f,
            skin.trimB * 0.25f,
            0.90f,
            0.24f,
            0.88f,
        )

        // Flanking biodomes & bastion towers unlocked via stronghold evolution tiers
        val tier = bonuses.strongholdTier.tierNumber
        if (tier >= 2) {
            for (side in floatArrayOf(-4.2f, 4.2f)) {
                setTransform(sx + side, 1.25f, sz + 1.8f, 0f, 2.2f, 2.6f, 2.2f)
                emit(
                    ModelAssetId.STRONGHOLD_BASTION,
                    skin.armorR * 0.82f,
                    skin.armorG * 0.84f,
                    skin.armorB * 0.90f,
                    0.06f,
                    0.18f,
                    0.26f,
                    0.86f,
                    0.28f,
                    0.90f,
                )
            }
        }
        if (tier >= 3 || bonuses.terraformingPercent >= 25) {
            val glow = 0.75f + 0.25f * sin(worldTime * 3.0f)
            for (side in floatArrayOf(-3.4f, 3.4f)) {
                setTransform(sx + side, 0.95f, sz - 1.2f, worldTime * 6f, 2.1f, 1.75f, 2.1f)
                emit(
                    ModelAssetId.STRONGHOLD_BIODOME,
                    0.16f,
                    0.82f,
                    0.54f,
                    0.12f * glow,
                    0.95f * glow,
                    0.52f * glow,
                    0.35f,
                    0.18f,
                    0.40f,
                )
            }
        }
    }

    private fun collectEnemy(
        e: EnemyUnit,
        worldTime: Float,
    ) {
        val yawDeg = e.yaw * RAD_TO_DEG
        val flash = e.hitFlash.coerceIn(0f, 1f)
        val frozen = e.freezeTimer > 0f
        val stunned = e.stunTimer > 0f
        val trait = e.eliteTrait
        val eliteScale = if (trait != null && !e.isBoss) 1.20f else 1.0f

        val emR =
            when {
                frozen -> 0.12f + flash * 1.2f
                stunned -> 0.22f
                trait != null -> trait.tintR * 0.70f + flash * 1.4f
                else -> flash * 1.85f
            }
        val emG =
            when {
                frozen -> 0.82f + flash * 0.8f
                stunned -> 0.90f
                trait != null -> trait.tintG * 0.70f + flash * 0.8f
                else -> flash * 0.95f
            }
        val emB =
            when {
                frozen -> 1.50f
                stunned -> 1.30f
                trait != null -> trait.tintB * 0.70f + flash * 0.4f
                else -> flash * 0.45f
            }

        val asset = modelForArchetype(e.archetype)
        val (baseScale, yOffset, ar, ag, ab) = styleForArchetype(e.archetype)
        val scale = baseScale * eliteScale

        // CMU mocap articulated pose + secondary follow-through layered on top of physics terrain-slope alignment
        val rig = e.mocapRig
        val bob =
            when {
                e.archetype.isAerial -> sin(worldTime * 3.1f + e.id) * 0.22f
                rig != null -> rig.pelvisBounceY * eliteScale
                else -> abs(sin(e.animPhase)) * 0.14f * eliteScale
            }
        val swayOffset = if (!e.archetype.isAerial && rig != null) rig.pelvisSwayX * eliteScale else 0f
        val rightX = cos(e.yaw)
        val rightZ = -sin(e.yaw)
        val spineCounterYaw = if (rig != null) rig.spineCounterYawDeg + rig.followThrough.headLagYawDeg * 0.35f else 0f
        val followPitch = if (rig != null) rig.spineLeanPitchDeg + rig.followThrough.torsoLagPitchDeg else 0f
        val followRoll = if (rig != null) rig.followThrough.torsoLagRollDeg else 0f
        val bankRoll =
            if (e.archetype.isAerial) {
                sin(worldTime * 2.2f + e.id) * 20f + followRoll * 0.4f
            } else {
                e.rollDeg + followRoll
            }
        val pitch = if (e.archetype.isAerial) -6f + followPitch * 0.4f else e.pitchDeg + followPitch

        // Emit articulated Verlet cloth cape / cloak segments if attached to this unit
        rig?.clothCape?.let { collectClothChain(it) }

        if (e.archetype == EnemyArchetype.CYBER_SERPENT || e.archetype == EnemyArchetype.RADIATION_LEVIATHAN) {
            // Articulated multi-segment biomechanical serpent chain
            val segCount = if (e.archetype == EnemyArchetype.RADIATION_LEVIATHAN) 5 else 4
            val c = cos(e.yaw)
            val s = sin(e.yaw)
            for (seg in 0 until segCount) {
                val segScale = scale * (1.0f - seg * 0.12f)
                val backDist = seg * 1.45f * eliteScale
                val sway = sin(e.animPhase * 1.6f - seg * 0.95f) * 0.55f * eliteScale
                val sx = e.x - s * backDist + c * sway
                val sz = e.z - c * backDist - s * sway
                val sy = TerrainHeightfield.getHeight(sx, sz) + yOffset * (1f - seg * 0.08f) + bob * 0.5f
                setTransform(sx, sy, sz, yawDeg + sway * 16f, segScale, segScale * 0.92f, segScale * 1.15f, pitch, bankRoll)
                emit(asset, ar, ag, ab, emR, emG, emB, 0.82f, 0.30f, 0.92f)
            }
            return
        }

        // Organic/cyborg units use low metallic to engage dramatic PBR subsurface scattering (SSS)
        val isOrganicOrCyborg =
            e.archetype == EnemyArchetype.CYBORG_TROOPER ||
                e.archetype == EnemyArchetype.CYBORG_BERSERKER ||
                e.archetype == EnemyArchetype.CYBORG_SHIELD_GUARD ||
                e.archetype == EnemyArchetype.MUTANT_STALKER_HOUND ||
                e.archetype == EnemyArchetype.RADIATION_LEVIATHAN
        val metallic = if (isOrganicOrCyborg) 0.16f else 0.86f
        val roughness = if (isOrganicOrCyborg) 0.42f else 0.26f

        // Render articulated multi-limb 3D hierarchy for bipedal humanoid/cyborg and mech rigs
        if (rig != null && !e.archetype.isAerial && rig.profile != MocapRigProfile.CMU_QUADRUPED_ARACHNID) {
            collectArticulatedBipedLimbs(
                e = e,
                rig = rig,
                asset = asset,
                scale = scale,
                eliteScale = eliteScale,
                yawDeg = yawDeg,
                pitch = pitch,
                bankRoll = bankRoll,
                ar = ar,
                ag = ag,
                ab = ab,
                emR = emR,
                emG = emG,
                emB = emB,
                metallic = metallic,
                roughness = roughness,
            )
            return
        }

        setTransform(
            e.x + rightX * swayOffset,
            e.y + yOffset * eliteScale + bob,
            e.z + rightZ * swayOffset,
            yawDeg + spineCounterYaw,
            scale,
            scale,
            scale,
            pitchDeg = pitch,
            rollDeg = bankRoll,
        )
        emit(asset, ar, ag, ab, emR, emG, emB, metallic, roughness, 0.94f)
    }

    /**
     * Emits a true articulated 3D limb hierarchy (pelvis -> spine/chest -> head,
     * left/right upper & lower arms, left/right thighs, calves, and strictly planted feet)
     * driven by CMU mocap keyframe curves + 2-bone leg IK + secondary follow-through.
     */
    private fun collectArticulatedBipedLimbs(
        e: EnemyUnit,
        rig: MocapRigState,
        asset: ModelAssetId,
        scale: Float,
        eliteScale: Float,
        yawDeg: Float,
        pitch: Float,
        bankRoll: Float,
        ar: Float,
        ag: Float,
        ab: Float,
        emR: Float,
        emG: Float,
        emB: Float,
        metallic: Float,
        roughness: Float,
    ) {
        val pose = rig.jointPose
        val p = rig.profile
        val s = (scale / 2.65f).coerceIn(0.75f, 2.6f)
        val fwdX = sin(e.yaw)
        val fwdZ = cos(e.yaw)
        val rightX = cos(e.yaw)
        val rightZ = -sin(e.yaw)

        val legHeight = (p.thighLength + p.shinLength) * 0.88f * s
        val pelvisX = e.x + rightX * (pose.pelvisSwayX * s)
        val pelvisY = e.y + legHeight + pose.pelvisOffsetY * s
        val pelvisZ = e.z + rightZ * (pose.pelvisSwayX * s)

        // 1. Pelvis / Hip Core
        setTransform(
            pelvisX,
            pelvisY,
            pelvisZ,
            yawDeg,
            0.85f * s,
            0.42f * s,
            0.65f * s,
            pitchDeg = pitch + pose.pelvisPitchDeg * 0.5f,
            rollDeg = bankRoll,
        )
        emit(
            ModelAssetId.STRONGHOLD_BASTION,
            ar * 0.78f,
            ag * 0.80f,
            ab * 0.85f,
            emR * 0.4f,
            emG * 0.4f,
            emB * 0.4f,
            metallic,
            roughness,
            0.85f,
        )

        // 2. Spine & Articulated Upper Torso / Chest (counter-rotating with CMU spine yaw + follow-through)
        val chestYaw = yawDeg + pose.spineYawDeg
        val chestPitch = pitch + pose.spinePitchDeg + pose.chestPitchDeg * 0.6f
        val chestX = pelvisX + fwdX * (sin(chestPitch * DEG_TO_RAD) * 0.35f * s)
        val chestY = pelvisY + 0.78f * s
        val chestZ = pelvisZ + fwdZ * (sin(chestPitch * DEG_TO_RAD) * 0.35f * s)
        setTransform(
            chestX,
            chestY,
            chestZ,
            chestYaw,
            scale * 0.62f,
            scale * 0.58f,
            scale * 0.56f,
            pitchDeg = chestPitch,
            rollDeg = bankRoll,
        )
        emit(asset, ar, ag, ab, emR, emG, emB, metallic, roughness, 0.94f)

        // 3. Articulated Head / Visor with independent yaw stabilization
        val headX = chestX + fwdX * (0.12f * s)
        val headY = chestY + 0.78f * s
        val headZ = chestZ + fwdZ * (0.12f * s)
        setTransform(
            headX,
            headY,
            headZ,
            chestYaw + pose.headYawDeg,
            0.52f * s,
            0.48f * s,
            0.56f * s,
            pitchDeg = pose.headPitchDeg,
            rollDeg = bankRoll * 0.4f,
        )
        emit(
            ModelAssetId.STRONGHOLD_TURRET,
            ar * 1.12f,
            ag * 1.12f,
            ab * 1.16f,
            emR + 0.35f,
            emG + 0.42f,
            emB + 0.55f,
            metallic,
            roughness * 0.75f,
            0.75f,
        )

        // 4. Articulated Left & Right Upper Arms + Forearms
        val chestRad = chestYaw * DEG_TO_RAD
        val cRightX = cos(chestRad)
        val cRightZ = -sin(chestRad)
        val cFwdX = sin(chestRad)
        val cFwdZ = cos(chestRad)
        val shoulderLat = 0.72f * s
        val upperArmLen = 0.56f * s
        val forearmLen = 0.52f * s
        for (side in -1..1 step 2) {
            val sideF = side.toFloat()
            val armPitch = if (side < 0) pose.leftUpperArmPitchDeg else pose.rightUpperArmPitchDeg
            val elbowFlex = if (side < 0) pose.leftForearmFlexDeg else pose.rightForearmFlexDeg
            val shX = chestX + cRightX * (shoulderLat * sideF)
            val shY = chestY + 0.28f * s
            val shZ = chestZ + cRightZ * (shoulderLat * sideF)

            val armRad = armPitch * DEG_TO_RAD
            val elbowX = shX + cFwdX * (sin(armRad) * upperArmLen)
            val elbowY = shY - cos(armRad) * upperArmLen
            val elbowZ = shZ + cFwdZ * (sin(armRad) * upperArmLen)

            // Upper arm
            setTransform(
                (shX + elbowX) * 0.5f,
                (shY + elbowY) * 0.5f,
                (shZ + elbowZ) * 0.5f,
                chestYaw,
                0.26f * s,
                upperArmLen * 1.08f,
                0.26f * s,
                pitchDeg = armPitch,
            )
            emit(
                ModelAssetId.MISSILE_WARHEAD,
                ar * 0.92f,
                ag * 0.92f,
                ab * 0.95f,
                emR * 0.45f,
                emG * 0.45f,
                emB * 0.45f,
                metallic,
                roughness,
                0.85f,
            )

            // Forearm / Weapon Limb
            val forePitch = armPitch + elbowFlex
            val foreRad = forePitch * DEG_TO_RAD
            val handX = elbowX + cFwdX * (sin(foreRad) * forearmLen)
            val handY = elbowY - cos(foreRad) * forearmLen
            val handZ = elbowZ + cFwdZ * (sin(foreRad) * forearmLen)
            setTransform(
                (elbowX + handX) * 0.5f,
                (elbowY + handY) * 0.5f,
                (elbowZ + handZ) * 0.5f,
                chestYaw,
                0.22f * s,
                forearmLen * 1.12f,
                0.24f * s,
                pitchDeg = forePitch,
            )
            emit(ModelAssetId.MISSILE_WARHEAD, ar * 1.08f, ag * 1.02f, ab * 1.02f, emR * 0.7f, emG * 0.6f, emB * 0.5f, 0.84f, 0.25f, 0.80f)
        }

        // 5. Articulated Left & Right Thighs, Calves, and Strictly Grounded Feet (2-bone IK + Foot Plant)
        val hipLat = p.hipLateralOffset * s
        val thighLen = p.thighLength * s
        val shinLen = p.shinLength * s
        for (side in -1..1 step 2) {
            val sideF = side.toFloat()
            val foot = if (side < 0) rig.leftFoot else rig.rightFoot
            val thighPitch = if (side < 0) pose.leftThighPitchDeg else pose.rightThighPitchDeg
            val kneeFlex = if (side < 0) pose.leftKneeFlexDeg else pose.rightKneeFlexDeg
            val anklePitch = if (side < 0) pose.leftAnklePitchDeg else pose.rightAnklePitchDeg

            val hipX = pelvisX + rightX * (hipLat * sideF)
            val hipY = pelvisY - 0.14f * s
            val hipZ = pelvisZ + rightZ * (hipLat * sideF)

            val thighRad = thighPitch * DEG_TO_RAD
            val kneeX = hipX + fwdX * (sin(thighRad) * thighLen)
            val kneeY = hipY - cos(thighRad) * thighLen
            val kneeZ = hipZ + fwdZ * (sin(thighRad) * thighLen)

            val footX = if (foot.initialized) foot.currentX else kneeX + fwdX * (sin((thighPitch - kneeFlex) * DEG_TO_RAD) * shinLen)
            val footY =
                if (foot.initialized) {
                    foot.currentY + 0.10f * s
                } else {
                    (kneeY - cos((thighPitch - kneeFlex) * DEG_TO_RAD) * shinLen).coerceAtLeast(e.y + 0.10f * s)
                }
            val footZ = if (foot.initialized) foot.currentZ else kneeZ + fwdZ * (sin((thighPitch - kneeFlex) * DEG_TO_RAD) * shinLen)

            // Thigh segment
            setTransform(
                (hipX + kneeX) * 0.5f,
                (hipY + kneeY) * 0.5f,
                (hipZ + kneeZ) * 0.5f,
                yawDeg,
                0.30f * s,
                thighLen * 1.08f,
                0.32f * s,
                pitchDeg = thighPitch,
            )
            emit(
                ModelAssetId.MISSILE_WARHEAD,
                ar * 0.86f,
                ag * 0.88f,
                ab * 0.92f,
                emR * 0.35f,
                emG * 0.35f,
                emB * 0.35f,
                metallic,
                roughness,
                0.88f,
            )

            // Calf / Shin segment
            val shinPitch = thighPitch - kneeFlex
            setTransform(
                (kneeX + footX) * 0.5f,
                (kneeY + footY) * 0.5f,
                (kneeZ + footZ) * 0.5f,
                yawDeg,
                0.26f * s,
                shinLen * 1.10f,
                0.28f * s,
                pitchDeg = shinPitch,
            )
            emit(
                ModelAssetId.MISSILE_WARHEAD,
                ar * 0.78f,
                ag * 0.82f,
                ab * 0.88f,
                emR * 0.35f,
                emG * 0.35f,
                emB * 0.35f,
                0.82f,
                0.30f,
                0.88f,
            )

            // Grounded Foot / Hydraulic Footpad
            setTransform(
                footX + fwdX * (0.14f * s),
                footY,
                footZ + fwdZ * (0.14f * s),
                yawDeg,
                0.38f * s,
                0.18f * s,
                0.58f * s,
                pitchDeg = anklePitch * 0.4f,
            )
            emit(
                ModelAssetId.STRONGHOLD_BASTION,
                ar * 0.72f,
                ag * 0.75f,
                ab * 0.80f,
                emR * 0.5f,
                emG * 0.5f,
                emB * 0.5f,
                0.88f,
                0.26f,
                0.90f,
            )
        }
    }

    private fun collectClothChain(cloth: ClothChainState) {
        val nodes = cloth.nodes
        if (nodes.size < 2) return
        for (i in 0 until nodes.size - 1) {
            val a = nodes[i]
            val b = nodes[i + 1]
            val mx = (a.x + b.x) * 0.5f
            val my = (a.y + b.y) * 0.5f
            val mz = (a.z + b.z) * 0.5f
            val dx = b.x - a.x
            val dy = b.y - a.y
            val dz = b.z - a.z
            val segLen = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.05f)
            val yawDeg = atan2(dx, dz) * RAD_TO_DEG
            val pitchDeg = (90f - asin((dy / segLen).coerceIn(-1f, 1f)) * RAD_TO_DEG)
            val taper = 1f - (i.toFloat() / nodes.size.toFloat()) * 0.18f
            setTransform(
                mx,
                my,
                mz,
                yawDeg,
                cloth.width * 1.35f * taper,
                segLen * 1.28f,
                0.10f,
                pitchDeg = pitchDeg,
            )
            emit(
                ModelAssetId.DEBRIS_FRAGMENT,
                cloth.colorR,
                cloth.colorG,
                cloth.colorB,
                cloth.colorR * 0.22f,
                cloth.colorG * 0.22f,
                cloth.colorB * 0.22f,
                0.04f,
                0.68f,
                0.20f,
            )
        }
    }

    private fun collectMissile(m: MissileProjectile) {
        val len = sqrt(m.dirX * m.dirX + m.dirY * m.dirY + m.dirZ * m.dirZ).coerceAtLeast(0.001f)
        val dx = m.dirX / len
        val dy = m.dirY / len
        val dz = m.dirZ / len
        val yawDeg = atan2(dx, dz) * RAD_TO_DEG
        val pitchDeg = (90f - asin(dy.coerceIn(-1f, 1f)) * RAD_TO_DEG)

        val (scale, ar, ag, ab, er, eg, eb) =
            when (m.kind) {
                WarheadKind.NUKE -> MissileStyle(2.15f, 0.92f, 0.72f, 0.20f, 2.2f, 1.1f, 0.2f)
                WarheadKind.CRYO -> MissileStyle(1.25f, 0.24f, 0.82f, 1.0f, 0.2f, 1.5f, 2.2f)
                WarheadKind.RAIL -> MissileStyle(1.35f, 0.68f, 0.44f, 1.0f, 1.3f, 0.5f, 2.4f)
                WarheadKind.CLUSTER_CHILD -> MissileStyle(0.85f, 0.95f, 0.55f, 0.18f, 1.6f, 0.6f, 0.15f)
                WarheadKind.STANDARD -> MissileStyle(1.25f, 0.86f, 0.42f, 0.18f, 1.5f, 0.55f, 0.15f)
            }

        setTransform(m.x, m.y, m.z, yawDeg, scale, scale * 1.45f, scale, pitchDeg = pitchDeg)
        emit(ModelAssetId.MISSILE_WARHEAD, ar, ag, ab, er, eg, eb, 0.88f, 0.22f, 0.65f)
    }

    private fun collectDebrisFragment(f: PhysicsDebrisFragment) {
        val fade = f.fadeFactor
        if (fade <= 0.02f) return
        val b = f.body
        setTransform(
            b.x,
            b.y,
            b.z,
            b.yawDeg,
            f.scaleX * fade,
            f.scaleY * fade,
            f.scaleZ * fade,
            pitchDeg = b.pitchDeg,
            rollDeg = b.rollDeg,
        )
        emit(
            ModelAssetId.DEBRIS_FRAGMENT,
            f.r,
            f.g,
            f.b,
            f.emissiveR * fade,
            f.emissiveG * fade,
            f.emissiveB * fade,
            0.78f,
            0.42f,
            0.85f,
        )
    }

    private fun setTransform(
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        pitchDeg: Float = 0f,
        rollDeg: Float = 0f,
    ) {
        BakedTransformMatrix.setTransform(modelMatrix, x, y, z, yawDeg, sx, sy, sz, pitchDeg, rollDeg)
    }

    private fun emit(
        assetId: ModelAssetId,
        ar: Float,
        ag: Float,
        ab: Float,
        er: Float,
        eg: Float,
        eb: Float,
        metallic: Float,
        roughness: Float,
        texMix: Float,
    ) {
        buckets[assetId.ordinal].append(modelMatrix, ar, ag, ab, er, eg, eb, metallic, roughness, texMix)
    }

    private data class EnemyStyle(
        val scale: Float,
        val yOffset: Float,
        val r: Float,
        val g: Float,
        val b: Float,
    )

    private data class MissileStyle(
        val scale: Float,
        val r: Float,
        val g: Float,
        val b: Float,
        val er: Float,
        val eg: Float,
        val eb: Float,
    )

    companion object {
        const val INSTANCE_FLOATS = DynamicEntityBatchBuilder.INSTANCE_FLOATS
        const val INSTANCE_STRIDE_BYTES = DynamicEntityBatchBuilder.INSTANCE_STRIDE_BYTES
        const val INITIAL_BUCKET_CAPACITY = 64
        val MODEL_COUNT: Int = ModelAssetId.entries.size
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()

        fun modelForArchetype(archetype: EnemyArchetype): ModelAssetId =
            when (archetype) {
                EnemyArchetype.ARACHNID -> ModelAssetId.ENEMY_ARACHNID

                EnemyArchetype.IRONCLAD -> ModelAssetId.ENEMY_IRONCLAD

                EnemyArchetype.VIPER -> ModelAssetId.ENEMY_VIPER

                EnemyArchetype.MORTAR -> ModelAssetId.ENEMY_MORTAR

                EnemyArchetype.COLOSSUS -> ModelAssetId.ENEMY_COLOSSUS

                EnemyArchetype.CYBORG_TROOPER,
                EnemyArchetype.CYBORG_BERSERKER,
                EnemyArchetype.CYBORG_SHIELD_GUARD,
                -> ModelAssetId.ENEMY_CYBORG_MECH

                EnemyArchetype.HOVER_DRONE,
                EnemyArchetype.CHRONO_WEAVER,
                EnemyArchetype.GRAVITY_ARCHITECT,
                -> ModelAssetId.ENEMY_HOVER_DRONE

                EnemyArchetype.CYBER_SERPENT,
                EnemyArchetype.RADIATION_LEVIATHAN,
                EnemyArchetype.MUTANT_STALKER_HOUND,
                -> ModelAssetId.ENEMY_SERPENT_SEGMENT

                EnemyArchetype.SKY_FORTRESS_CARRIER,
                EnemyArchetype.VALKYRIE_DREADNOUGHT,
                EnemyArchetype.GESTALT_SWARM_HIVE,
                -> ModelAssetId.ENEMY_SKY_CARRIER

                EnemyArchetype.JUGGERNAUT_EXCAVATOR,
                EnemyArchetype.PLASMA_FORGE_TITAN,
                EnemyArchetype.MECHA_CENTAUR,
                EnemyArchetype.TESLA_STORM_RIG,
                -> ModelAssetId.ENEMY_SIEGE_WALKER
            }

        private fun styleForArchetype(archetype: EnemyArchetype): EnemyStyle =
            when (archetype) {
                EnemyArchetype.ARACHNID -> EnemyStyle(2.35f, 0.85f, 0.30f, 0.33f, 0.38f)
                EnemyArchetype.IRONCLAD -> EnemyStyle(3.15f, 1.55f, 0.36f, 0.38f, 0.44f)
                EnemyArchetype.VIPER -> EnemyStyle(3.20f, 0.0f, 0.24f, 0.30f, 0.42f)
                EnemyArchetype.MORTAR -> EnemyStyle(3.00f, 0.95f, 0.42f, 0.36f, 0.28f)
                EnemyArchetype.COLOSSUS -> EnemyStyle(6.20f, 3.15f, 0.44f, 0.22f, 0.24f)
                EnemyArchetype.CYBORG_TROOPER -> EnemyStyle(2.45f, 1.25f, 0.22f, 0.34f, 0.44f)
                EnemyArchetype.CYBORG_BERSERKER -> EnemyStyle(2.60f, 1.30f, 0.48f, 0.20f, 0.22f)
                EnemyArchetype.CYBORG_SHIELD_GUARD -> EnemyStyle(2.85f, 1.40f, 0.24f, 0.40f, 0.48f)
                EnemyArchetype.HOVER_DRONE -> EnemyStyle(2.40f, 0.0f, 0.28f, 0.34f, 0.46f)
                EnemyArchetype.CHRONO_WEAVER -> EnemyStyle(3.10f, 0.0f, 0.38f, 0.26f, 0.56f)
                EnemyArchetype.GRAVITY_ARCHITECT -> EnemyStyle(3.60f, 0.0f, 0.26f, 0.24f, 0.48f)
                EnemyArchetype.CYBER_SERPENT -> EnemyStyle(2.25f, 0.72f, 0.24f, 0.42f, 0.34f)
                EnemyArchetype.RADIATION_LEVIATHAN -> EnemyStyle(3.40f, 1.10f, 0.30f, 0.52f, 0.24f)
                EnemyArchetype.MUTANT_STALKER_HOUND -> EnemyStyle(2.10f, 0.65f, 0.42f, 0.28f, 0.24f)
                EnemyArchetype.SKY_FORTRESS_CARRIER -> EnemyStyle(5.80f, 0.0f, 0.34f, 0.36f, 0.44f)
                EnemyArchetype.VALKYRIE_DREADNOUGHT -> EnemyStyle(4.40f, 0.0f, 0.42f, 0.28f, 0.38f)
                EnemyArchetype.GESTALT_SWARM_HIVE -> EnemyStyle(4.20f, 0.0f, 0.34f, 0.42f, 0.28f)
                EnemyArchetype.JUGGERNAUT_EXCAVATOR -> EnemyStyle(4.40f, 1.75f, 0.48f, 0.34f, 0.20f)
                EnemyArchetype.PLASMA_FORGE_TITAN -> EnemyStyle(5.20f, 2.25f, 0.52f, 0.24f, 0.18f)
                EnemyArchetype.MECHA_CENTAUR -> EnemyStyle(3.40f, 1.45f, 0.36f, 0.34f, 0.42f)
                EnemyArchetype.TESLA_STORM_RIG -> EnemyStyle(3.75f, 1.55f, 0.22f, 0.36f, 0.52f)
            }

        private fun allocateDirectFloatBuffer(floatCapacity: Int): FloatBuffer =
            ByteBuffer
                .allocateDirect(floatCapacity * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
    }
}
