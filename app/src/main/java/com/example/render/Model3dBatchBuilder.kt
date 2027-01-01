package com.example.render

import com.example.data.DefenseShip
import com.example.data.EnemyArchetype
import com.example.data.SettlementCombatBonuses
import com.example.data.SiloSkin
import com.example.game.ClothChainState
import com.example.game.EnemyUnit
import com.example.game.MissileProjectile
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
        val castsShadow: Boolean,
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
            // Fire/projectiles (missiles) and transient shrapnel/sparks (debris) must never cast shadows
            val castsShadow =
                asset != ModelAssetId.MISSILE_WARHEAD &&
                    asset != ModelAssetId.DEBRIS_FRAGMENT
            ModelBucket(asset, useMechTex, castsShadow, initialBucketCapacity)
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

        val asset = modelForArchetype(e.archetype)
        val style = styleForArchetype(e.archetype)
        val baseScale = style.scale
        val yOffset = style.yOffset
        val ar = style.r
        val ag = style.g
        val ab = style.b
        val scale = baseScale * eliteScale

        val emR =
            when {
                frozen -> 0.12f + flash * 1.2f
                stunned -> 0.22f
                trait != null -> trait.tintR * 0.70f + flash * 1.4f
                else -> style.emR + flash * 1.85f
            }
        val emG =
            when {
                frozen -> 0.82f + flash * 0.8f
                stunned -> 0.90f
                trait != null -> trait.tintG * 0.70f + flash * 0.8f
                else -> style.emG + flash * 0.95f
            }
        val emB =
            when {
                frozen -> 1.50f
                stunned -> 1.30f
                trait != null -> trait.tintB * 0.70f + flash * 0.4f
                else -> style.emB + flash * 0.45f
            }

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
                sin(worldTime * 2.2f + e.id) * 18f + followRoll * 0.4f
            } else {
                e.rollDeg + followRoll
            }
        val pitch = if (e.archetype.isAerial) -6f + followPitch * 0.4f else e.pitchDeg + followPitch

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
                emit(asset, ar, ag, ab, emR, emG, emB, style.metallic, style.roughness, 0.92f)
            }
            return
        }

        // Render each enemy as its cohesive sculpted 3D model so it has crisp proportions and casts 1 clean shadow
        val extraYaw =
            if (e.archetype == EnemyArchetype.GRAVITY_ARCHITECT) {
                worldTime * 38f
            } else {
                spineCounterYaw
            }
        setTransform(
            e.x + rightX * swayOffset,
            e.y + yOffset * eliteScale + bob,
            e.z + rightZ * swayOffset,
            yawDeg + extraYaw,
            scale,
            scale,
            scale,
            pitchDeg = pitch,
            rollDeg = bankRoll,
        )
        emit(asset, ar, ag, ab, emR, emG, emB, style.metallic, style.roughness, 0.94f)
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
        val emR: Float = 0.04f,
        val emG: Float = 0.06f,
        val emB: Float = 0.08f,
        val metallic: Float = 0.84f,
        val roughness: Float = 0.28f,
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

        fun modelForArchetype(archetype: EnemyArchetype): ModelAssetId =
            when (archetype) {
                EnemyArchetype.ARACHNID -> ModelAssetId.ENEMY_ARACHNID

                EnemyArchetype.IRONCLAD,
                EnemyArchetype.MECHA_CENTAUR,
                -> ModelAssetId.ENEMY_IRONCLAD

                EnemyArchetype.VIPER,
                EnemyArchetype.VALKYRIE_DREADNOUGHT,
                -> ModelAssetId.ENEMY_VIPER

                EnemyArchetype.MORTAR -> ModelAssetId.ENEMY_MORTAR

                EnemyArchetype.COLOSSUS,
                EnemyArchetype.PLASMA_FORGE_TITAN,
                -> ModelAssetId.ENEMY_COLOSSUS

                EnemyArchetype.CYBORG_TROOPER,
                EnemyArchetype.CYBORG_BERSERKER,
                -> ModelAssetId.ENEMY_CYBORG_MECH

                EnemyArchetype.CYBORG_SHIELD_GUARD -> ModelAssetId.ENEMY_SIEGE_WALKER

                EnemyArchetype.HOVER_DRONE,
                EnemyArchetype.CHRONO_WEAVER,
                -> ModelAssetId.ENEMY_HOVER_DRONE

                EnemyArchetype.GRAVITY_ARCHITECT -> ModelAssetId.ENEMY_GRAVITY_ARCHITECT

                EnemyArchetype.CYBER_SERPENT,
                EnemyArchetype.RADIATION_LEVIATHAN,
                -> ModelAssetId.ENEMY_SERPENT_SEGMENT

                EnemyArchetype.MUTANT_STALKER_HOUND -> ModelAssetId.ENEMY_MUTANT_HOUND

                EnemyArchetype.SKY_FORTRESS_CARRIER -> ModelAssetId.ENEMY_SKY_CARRIER

                EnemyArchetype.GESTALT_SWARM_HIVE -> ModelAssetId.ENEMY_SWARM_HIVE

                EnemyArchetype.JUGGERNAUT_EXCAVATOR -> ModelAssetId.ENEMY_JUGGERNAUT_DRILL

                EnemyArchetype.TESLA_STORM_RIG -> ModelAssetId.ENEMY_TESLA_RIG
            }

        private fun styleForArchetype(archetype: EnemyArchetype): EnemyStyle =
            when (archetype) {
                EnemyArchetype.ARACHNID -> {
                    EnemyStyle(2.55f, 0.72f, 0.34f, 0.38f, 0.44f, 0.14f, 0.04f, 0.04f, 0.84f, 0.28f)
                }

                EnemyArchetype.IRONCLAD -> {
                    EnemyStyle(3.25f, 1.38f, 0.40f, 0.42f, 0.48f, 0.10f, 0.16f, 0.22f, 0.88f, 0.24f)
                }

                EnemyArchetype.VIPER -> {
                    EnemyStyle(3.30f, 0.0f, 0.28f, 0.34f, 0.46f, 0.08f, 0.18f, 0.30f, 0.86f, 0.22f)
                }

                EnemyArchetype.MORTAR -> {
                    EnemyStyle(3.15f, 1.15f, 0.48f, 0.40f, 0.30f, 0.18f, 0.10f, 0.04f, 0.82f, 0.32f)
                }

                EnemyArchetype.COLOSSUS -> {
                    EnemyStyle(6.30f, 3.15f, 0.50f, 0.24f, 0.26f, 0.28f, 0.08f, 0.05f, 0.88f, 0.24f)
                }

                EnemyArchetype.CYBORG_TROOPER -> {
                    EnemyStyle(2.70f, 1.35f, 0.28f, 0.40f, 0.52f, 0.06f, 0.20f, 0.32f, 0.22f, 0.38f)
                }

                EnemyArchetype.CYBORG_BERSERKER -> {
                    EnemyStyle(2.90f, 1.45f, 0.54f, 0.22f, 0.24f, 0.30f, 0.08f, 0.06f, 0.20f, 0.40f)
                }

                EnemyArchetype.CYBORG_SHIELD_GUARD -> {
                    EnemyStyle(3.20f, 1.52f, 0.28f, 0.46f, 0.56f, 0.08f, 0.26f, 0.38f, 0.78f, 0.26f)
                }

                EnemyArchetype.HOVER_DRONE -> {
                    EnemyStyle(2.60f, 0.0f, 0.32f, 0.40f, 0.52f, 0.08f, 0.22f, 0.34f, 0.86f, 0.22f)
                }

                EnemyArchetype.CHRONO_WEAVER -> {
                    EnemyStyle(3.20f, 0.0f, 0.42f, 0.30f, 0.62f, 0.20f, 0.10f, 0.38f, 0.82f, 0.22f)
                }

                EnemyArchetype.GRAVITY_ARCHITECT -> {
                    EnemyStyle(3.90f, 0.0f, 0.34f, 0.28f, 0.56f, 0.26f, 0.12f, 0.46f, 0.88f, 0.18f)
                }

                EnemyArchetype.CYBER_SERPENT -> {
                    EnemyStyle(2.45f, 0.82f, 0.28f, 0.48f, 0.38f, 0.08f, 0.32f, 0.16f, 0.32f, 0.34f)
                }

                EnemyArchetype.RADIATION_LEVIATHAN -> {
                    EnemyStyle(3.55f, 1.15f, 0.34f, 0.58f, 0.26f, 0.14f, 0.42f, 0.10f, 0.18f, 0.42f)
                }

                EnemyArchetype.MUTANT_STALKER_HOUND -> {
                    EnemyStyle(2.55f, 0.88f, 0.42f, 0.52f, 0.26f, 0.14f, 0.36f, 0.08f, 0.14f, 0.46f)
                }

                EnemyArchetype.SKY_FORTRESS_CARRIER -> {
                    EnemyStyle(6.00f, 0.0f, 0.38f, 0.42f, 0.50f, 0.08f, 0.18f, 0.30f, 0.88f, 0.24f)
                }

                EnemyArchetype.VALKYRIE_DREADNOUGHT -> {
                    EnemyStyle(4.60f, 0.0f, 0.46f, 0.30f, 0.42f, 0.24f, 0.08f, 0.24f, 0.88f, 0.20f)
                }

                EnemyArchetype.GESTALT_SWARM_HIVE -> {
                    EnemyStyle(4.40f, 0.0f, 0.36f, 0.50f, 0.30f, 0.12f, 0.38f, 0.12f, 0.28f, 0.36f)
                }

                EnemyArchetype.JUGGERNAUT_EXCAVATOR -> {
                    EnemyStyle(4.50f, 2.05f, 0.58f, 0.40f, 0.20f, 0.26f, 0.14f, 0.04f, 0.84f, 0.30f)
                }

                EnemyArchetype.PLASMA_FORGE_TITAN -> {
                    EnemyStyle(5.40f, 2.65f, 0.56f, 0.28f, 0.20f, 0.36f, 0.14f, 0.04f, 0.86f, 0.24f)
                }

                EnemyArchetype.MECHA_CENTAUR -> {
                    EnemyStyle(3.50f, 1.50f, 0.40f, 0.38f, 0.48f, 0.14f, 0.18f, 0.26f, 0.86f, 0.26f)
                }

                EnemyArchetype.TESLA_STORM_RIG -> {
                    EnemyStyle(3.95f, 1.65f, 0.28f, 0.42f, 0.58f, 0.12f, 0.26f, 0.46f, 0.88f, 0.20f)
                }
            }

        private fun allocateDirectFloatBuffer(floatCapacity: Int): FloatBuffer =
            ByteBuffer
                .allocateDirect(floatCapacity * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
    }
}
