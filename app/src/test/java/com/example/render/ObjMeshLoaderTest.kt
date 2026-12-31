package com.example.render

import com.example.data.DefenseShip
import com.example.data.EnemyArchetype
import com.example.data.SiloSkin
import com.example.game.EnemyUnit
import com.example.game.MissileProjectile
import com.example.game.ModularBaseState
import com.example.game.PhysicsBody3D
import com.example.game.PhysicsDebrisFragment
import com.example.game.WarheadKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class ObjMeshLoaderTest {
    private fun resolveAssetsDir(): File {
        val candidates =
            listOf(
                File("src/main/assets"),
                File("app/src/main/assets"),
            )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate app/src/main/assets directory from ${File(".").absolutePath}")
    }

    @Test
    fun allBundledObjAssets_parseCleanlyWithSmoothNormalsAndValidIndices() {
        val assetsDir = resolveAssetsDir()
        for (asset in ModelAssetId.entries) {
            val file = File(assetsDir, asset.assetPath)
            assertTrue("Missing 3D asset file: ${file.path}", file.exists())
            val raw = file.inputStream().use { ObjMeshLoader.parseStream(it) }
            val vertCount = raw.vertices.size / 8
            val triCount = raw.indices.size / 3

            assertTrue("${asset.name} must have vertices", vertCount >= 24)
            assertTrue("${asset.name} must have triangles", triCount >= 24)
            assertEquals("${asset.name} vertex float alignment", 0, raw.vertices.size % 8)
            assertEquals("${asset.name} triangle index alignment", 0, raw.indices.size % 3)

            // Verify all indices are in bounds
            for (idx in raw.indices) {
                assertTrue("${asset.name} index $idx out of bounds $vertCount", idx in 0 until vertCount)
            }

            // Verify every vertex has finite position and unit-length normal
            for (v in 0 until vertCount) {
                val base = v * 8
                val nx = raw.vertices[base + 3]
                val ny = raw.vertices[base + 4]
                val nz = raw.vertices[base + 5]
                val nLen = sqrt(nx * nx + ny * ny + nz * nz)
                assertTrue(
                    "${asset.name} vertex $v normal length $nLen should be ~1.0",
                    abs(nLen - 1.0f) < 0.05f,
                )
            }
        }
    }

    @Test
    fun parseText_triangulatesQuadsAndComputesSmoothNormalsWhenOmitted() {
        val quadObj =
            """
            # Simple quad without normals
            v 0.0 0.0 0.0
            v 1.0 0.0 0.0
            v 1.0 1.0 0.0
            v 0.0 1.0 0.0
            vt 0.0 0.0
            vt 1.0 0.0
            vt 1.0 1.0
            vt 0.0 1.0
            f 1/1 2/2 3/3 4/4
            """.trimIndent()
        val raw = ObjMeshLoader.parseText(quadObj)
        assertEquals("Quad should triangulate to 2 triangles (6 indices)", 6, raw.indices.size)
        assertEquals("Should contain 4 unique vertices", 4, raw.vertices.size / 8)
        // Normal should point along +Z
        assertEquals(0f, raw.vertices[3], 1e-4f)
        assertEquals(0f, raw.vertices[4], 1e-4f)
        assertEquals(1f, raw.vertices[5], 1e-4f)
    }

    @Test
    fun model3dBatchBuilder_batchesAll21EnemyArchetypesStrongholdMissilesAndDebris() {
        val builder = Model3dBatchBuilder()
        val enemies =
            EnemyArchetype.entries.mapIndexed { idx, archetype ->
                EnemyUnit(
                    id = idx + 1,
                    archetype = archetype,
                    x = -12f + (idx % 7) * 4f,
                    y = 0.5f,
                    z = -28f + (idx / 7) * 7f,
                    yaw = 0.25f,
                    hp = 100f,
                    maxHp = 100f,
                    pitchDeg = 8f,
                    rollDeg = -4f,
                )
            }
        val missiles =
            listOf(
                MissileProjectile(
                    id = 100,
                    kind = WarheadKind.STANDARD,
                    startX = 0f,
                    startY = 2f,
                    startZ = 14f,
                    targetX = 0f,
                    targetY = 0f,
                    targetZ = -18f,
                    apexHeight = 10f,
                    duration = 1.5f,
                    damage = 80f,
                    blastRadius = 5f,
                    x = 0f,
                    y = 8f,
                    z = -2f,
                    dirX = 0f,
                    dirY = 0.4f,
                    dirZ = -0.9f,
                ),
            )
        val debris =
            listOf(
                PhysicsDebrisFragment(
                    body = PhysicsBody3D(x = 1f, y = 2f, z = -10f, pitchDeg = 45f, yawDeg = 30f, rollDeg = 15f),
                    scaleX = 0.4f,
                    scaleY = 0.3f,
                    scaleZ = 0.4f,
                    r = 0.4f,
                    g = 0.3f,
                    b = 0.25f,
                ),
            )

        builder.collectFrame(
            selectedShip = DefenseShip.VANGUARD_SILO,
            selectedSkin = SiloSkin.DESERT_VANGUARD,
            modularBaseState = ModularBaseState(),
            siloRecoil = 0.1f,
            leftTurretYaw = 0.2f,
            rightTurretYaw = -0.2f,
            worldTime = 3.5f,
            enemies = enemies,
            missiles = missiles,
            debrisFragments = debris,
        )

        assertTrue("Stronghold bastion must be batched", builder.bucketFor(ModelAssetId.STRONGHOLD_BASTION).instanceCount >= 1)
        assertTrue("Stronghold turrets must be batched", builder.bucketFor(ModelAssetId.STRONGHOLD_TURRET).instanceCount >= 2)
        assertEquals("Missile warhead must be batched", 1, builder.bucketFor(ModelAssetId.MISSILE_WARHEAD).instanceCount)
        assertEquals("3D debris fragment must be batched", 1, builder.bucketFor(ModelAssetId.DEBRIS_FRAGMENT).instanceCount)
        assertTrue("All enemy models should produce instances", builder.totalInstanceCount() >= enemies.size + 4)
    }
}
