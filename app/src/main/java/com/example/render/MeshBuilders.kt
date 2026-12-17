package com.example.render

import android.opengl.GLES30
import com.example.data.BattleMap
import com.example.game.CanyonProp
import com.example.game.PropKind
import com.example.game.TerrainHeightfield
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal class MeshGeometry(
    val vertices: FloatArray,
    val indices: IntArray,
)

open class GlMesh(
    val vao: Int,
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int,
) {
    fun draw() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    open fun release() {
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(ibo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}

class RawMeshData(
    val vertices: FloatArray,
    val indices: IntArray,
)

/**
 * Pure-Kotlin column-major 4x4 transform helpers matching android.opengl.Matrix
 * (setIdentityM, translateM, rotateM, scaleM) so static mesh baking runs identically
 * on Android and in JVM unit tests.
 */
object BakedTransformMatrix {
    fun setIdentity(m: FloatArray) {
        for (i in 0 until 16) m[i] = 0f
        m[0] = 1f
        m[5] = 1f
        m[10] = 1f
        m[15] = 1f
    }

    fun translate(
        m: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
    ) {
        for (i in 0 until 4) {
            m[12 + i] += m[i] * tx + m[4 + i] * ty + m[8 + i] * tz
        }
    }

    fun scale(
        m: FloatArray,
        sx: Float,
        sy: Float,
        sz: Float,
    ) {
        for (i in 0 until 4) {
            m[i] *= sx
            m[4 + i] *= sy
            m[8 + i] *= sz
        }
    }

    fun rotateX(
        m: FloatArray,
        deg: Float,
    ) {
        val rad = deg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        for (i in 0 until 4) {
            val m1 = m[4 + i]
            val m2 = m[8 + i]
            m[4 + i] = m1 * c + m2 * s
            m[8 + i] = -m1 * s + m2 * c
        }
    }

    fun rotateY(
        m: FloatArray,
        deg: Float,
    ) {
        val rad = deg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        for (i in 0 until 4) {
            val m0 = m[i]
            val m2 = m[8 + i]
            m[i] = m0 * c - m2 * s
            m[8 + i] = m0 * s + m2 * c
        }
    }

    fun rotateZ(
        m: FloatArray,
        deg: Float,
    ) {
        val rad = deg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        for (i in 0 until 4) {
            val m0 = m[i]
            val m1 = m[4 + i]
            m[i] = m0 * c + m1 * s
            m[4 + i] = -m0 * s + m1 * c
        }
    }

    fun setTransform(
        m: FloatArray,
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
        setIdentity(m)
        translate(m, x, y, z)
        if (yawDeg != 0f) rotateY(m, yawDeg)
        if (pitchDeg != 0f) rotateX(m, pitchDeg)
        if (rollDeg != 0f) rotateZ(m, rollDeg)
        scale(m, sx, sy, sz)
    }
}

/**
 * CPU builder that merges static PBR sub-parts into a single world-space vertex/index buffer.
 * Vertex layout (24 floats): pos(3), normal(3), uv(2), albedo(3), emissive(3),
 * material(3: metallic, roughness, texMix), facadeParams(4: cols, rows, seed, mode),
 * facadeGlowColor(3: r, g, b).
 * Normals are transformed via mat3(modelMatrix) * normal without normalizing, matching GlShaders.ENTITY_VERTEX.
 */
class StaticPbrMeshBuilder(
    initialVertexCapacity: Int = 1024,
    initialIndexCapacity: Int = 2048,
) {
    private var vertData = FloatArray(initialVertexCapacity * VERTEX_FLOATS)
    private var vertFloatCount = 0
    private var idxData = IntArray(initialIndexCapacity)
    private var idxCount = 0
    var partCount: Int = 0
        private set

    val vertexCount: Int get() = vertFloatCount / VERTEX_FLOATS
    val indexCount: Int get() = idxCount

    fun isEmpty(): Boolean = idxCount == 0

    fun addPart(
        raw: RawMeshData,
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
        facadeCols: Float = 0f,
        facadeRows: Float = 0f,
        facadeSeed: Float = 0f,
        facadeMode: Float = 0f,
        facadeGlowR: Float = 0f,
        facadeGlowG: Float = 0f,
        facadeGlowB: Float = 0f,
    ) {
        val srcVerts = raw.vertices
        val srcVertCount = srcVerts.size / 8
        val srcIndices = raw.indices
        val baseVertex = vertexCount

        ensureVertexCapacity(vertFloatCount + srcVertCount * VERTEX_FLOATS)
        ensureIndexCapacity(idxCount + srcIndices.size)

        val m0 = modelMatrix[0]
        val m1 = modelMatrix[1]
        val m2 = modelMatrix[2]
        val m4 = modelMatrix[4]
        val m5 = modelMatrix[5]
        val m6 = modelMatrix[6]
        val m8 = modelMatrix[8]
        val m9 = modelMatrix[9]
        val m10 = modelMatrix[10]
        val m12 = modelMatrix[12]
        val m13 = modelMatrix[13]
        val m14 = modelMatrix[14]

        var out = vertFloatCount
        var src = 0
        for (v in 0 until srcVertCount) {
            val px = srcVerts[src]
            val py = srcVerts[src + 1]
            val pz = srcVerts[src + 2]
            val nx = srcVerts[src + 3]
            val ny = srcVerts[src + 4]
            val nz = srcVerts[src + 5]
            val u = srcVerts[src + 6]
            val tv = srcVerts[src + 7]
            src += 8

            // World-space position: uModel * vec4(aPos, 1.0)
            vertData[out++] = m0 * px + m4 * py + m8 * pz + m12
            vertData[out++] = m1 * px + m5 * py + m9 * pz + m13
            vertData[out++] = m2 * px + m6 * py + m10 * pz + m14

            // Unnormalized world-space normal: mat3(uModel) * aNormal
            vertData[out++] = m0 * nx + m4 * ny + m8 * nz
            vertData[out++] = m1 * nx + m5 * ny + m9 * nz
            vertData[out++] = m2 * nx + m6 * ny + m10 * nz

            // UV
            vertData[out++] = u
            vertData[out++] = tv

            // Albedo
            vertData[out++] = ar
            vertData[out++] = ag
            vertData[out++] = ab

            // Emissive
            vertData[out++] = er
            vertData[out++] = eg
            vertData[out++] = eb

            // Material (metallic, roughness, texMix)
            vertData[out++] = metallic
            vertData[out++] = roughness
            vertData[out++] = texMix

            // Facade params (cols, rows, seed, mode)
            vertData[out++] = facadeCols
            vertData[out++] = facadeRows
            vertData[out++] = facadeSeed
            vertData[out++] = facadeMode

            // Facade glow color (r, g, b)
            vertData[out++] = facadeGlowR
            vertData[out++] = facadeGlowG
            vertData[out++] = facadeGlowB
        }
        vertFloatCount = out

        var iOut = idxCount
        for (i in srcIndices.indices) {
            idxData[iOut++] = baseVertex + srcIndices[i]
        }
        idxCount = iOut
        partCount++
    }

    fun toRawMeshData(): RawMeshData = RawMeshData(vertData.copyOf(vertFloatCount), idxData.copyOf(idxCount))

    fun build(): GlMesh? {
        if (isEmpty()) return null
        val raw = toRawMeshData()
        return MeshBuilders.uploadStaticPbrMesh(raw.vertices, raw.indices)
    }

    private fun ensureVertexCapacity(needed: Int) {
        if (needed <= vertData.size) return
        var newCap = vertData.size.coerceAtLeast(VERTEX_FLOATS * 64)
        while (newCap < needed) newCap *= 2
        vertData = vertData.copyOf(newCap)
    }

    private fun ensureIndexCapacity(needed: Int) {
        if (needed <= idxData.size) return
        var newCap = idxData.size.coerceAtLeast(256)
        while (newCap < needed) newCap *= 2
        idxData = idxData.copyOf(newCap)
    }

    companion object {
        const val VERTEX_FLOATS = 24
    }
}

/**
 * CPU builder that merges static contact shadow discs into a single world-space buffer.
 * Vertex layout (6 floats): pos(3), uv(2), opacity(1).
 */
class StaticShadowMeshBuilder(
    initialVertexCapacity: Int = 512,
    initialIndexCapacity: Int = 1024,
) {
    private var vertData = FloatArray(initialVertexCapacity * VERTEX_FLOATS)
    private var vertFloatCount = 0
    private var idxData = IntArray(initialIndexCapacity)
    private var idxCount = 0
    var discCount: Int = 0
        private set

    val vertexCount: Int get() = vertFloatCount / VERTEX_FLOATS
    val indexCount: Int get() = idxCount

    fun isEmpty(): Boolean = idxCount == 0

    fun addShadowDisc(
        rawDisc: RawMeshData,
        x: Float,
        groundY: Float,
        z: Float,
        radius: Float,
        opacity: Float,
    ) {
        val srcVerts = rawDisc.vertices
        val srcVertCount = srcVerts.size / 8
        val srcIndices = rawDisc.indices
        val baseVertex = vertexCount

        ensureVertexCapacity(vertFloatCount + srcVertCount * VERTEX_FLOATS)
        ensureIndexCapacity(idxCount + srcIndices.size)

        val ty = groundY + 0.06f
        var out = vertFloatCount
        var src = 0
        for (v in 0 until srcVertCount) {
            val px = srcVerts[src]
            val py = srcVerts[src + 1]
            val pz = srcVerts[src + 2]
            val u = srcVerts[src + 6]
            val tv = srcVerts[src + 7]
            src += 8

            // Matches setTransform(x, groundY + 0.06f, z, 0f, radius, 1f, radius)
            vertData[out++] = px * radius + x
            vertData[out++] = py + ty
            vertData[out++] = pz * radius + z
            vertData[out++] = u
            vertData[out++] = tv
            vertData[out++] = opacity
        }
        vertFloatCount = out

        var iOut = idxCount
        for (i in srcIndices.indices) {
            idxData[iOut++] = baseVertex + srcIndices[i]
        }
        idxCount = iOut
        discCount++
    }

    fun toRawMeshData(): RawMeshData = RawMeshData(vertData.copyOf(vertFloatCount), idxData.copyOf(idxCount))

    fun build(): GlMesh? {
        if (isEmpty()) return null
        val raw = toRawMeshData()
        return MeshBuilders.uploadStaticShadowMesh(raw.vertices, raw.indices)
    }

    private fun ensureVertexCapacity(needed: Int) {
        if (needed <= vertData.size) return
        var newCap = vertData.size.coerceAtLeast(VERTEX_FLOATS * 64)
        while (newCap < needed) newCap *= 2
        vertData = vertData.copyOf(newCap)
    }

    private fun ensureIndexCapacity(needed: Int) {
        if (needed <= idxData.size) return
        var newCap = idxData.size.coerceAtLeast(256)
        while (newCap < needed) newCap *= 2
        idxData = idxData.copyOf(newCap)
    }

    companion object {
        const val VERTEX_FLOATS = 6
    }
}

class BakedSceneryResult(
    val cliffBuilder: StaticPbrMeshBuilder,
    val armorBuilder: StaticPbrMeshBuilder,
    val shadowBuilder: StaticShadowMeshBuilder,
)

/**
 * Pure-CPU baker for static map scenery (texCliff & texArmor buckets) and static contact shadows.
 * Keeps exact visual parity with AtomStrikeRenderer while enabling JVM unit verification.
 */
object StaticSceneryBaker {
    private val boxRaw by lazy { MeshBuilders.unitBoxData() }
    private val armoredHullRaw by lazy { MeshBuilders.armoredHullData(8, 0.74f) }
    private val boulderRaw by lazy { MeshBuilders.boulderData() }
    private val cylRaw by lazy { MeshBuilders.cylinderData(12) }
    private val coneRaw by lazy { MeshBuilders.coneData(12) }
    private val shadowDiscRaw by lazy { MeshBuilders.shadowDiscData(20) }

    fun cityNeonColor(
        map: BattleMap,
        variant: Int,
    ): Triple<Float, Float, Float> =
        when (map) {
            BattleMap.NEW_YORK -> {
                when (variant % 3) {
                    1 -> Triple(1.0f, 0.78f, 0.34f)

                    // Warm Midtown Art Deco gold
                    2 -> Triple(0.42f, 0.86f, 1.0f)

                    // Sky-ice cyan
                    else -> Triple(0.08f, 0.94f, 1.0f) // Electric Aegis cyan
                }
            }

            BattleMap.TOKYO -> {
                when (variant % 3) {
                    1 -> Triple(1.0f, 0.24f, 0.42f)

                    // Minato vermilion-magenta
                    2 -> Triple(1.0f, 0.62f, 0.16f)

                    // Tokyo Tower warm amber
                    else -> Triple(0.10f, 0.94f, 1.0f) // Neon ward cyan
                }
            }

            BattleMap.LONDON -> {
                when (variant % 3) {
                    1 -> Triple(1.0f, 0.74f, 0.28f)

                    // Clockface & Embankment warm gold
                    2 -> Triple(0.28f, 0.82f, 0.96f)

                    // Thames perimeter cyan
                    else -> Triple(1.0f, 0.56f, 0.20f) // Fortified bridge amber
                }
            }

            BattleMap.PARIS -> {
                when (variant % 3) {
                    1 -> Triple(0.76f, 0.54f, 1.0f)

                    // Twilight Parisian violet
                    else -> Triple(1.0f, 0.84f, 0.42f) // Champagne Eiffel gold
                }
            }

            else -> {
                Triple(map.neonR, map.neonG, map.neonB)
            }
        }

    fun bakeMap(
        props: List<CanyonProp>,
        map: BattleMap,
    ): BakedSceneryResult {
        val cliff = StaticPbrMeshBuilder()
        val armor = StaticPbrMeshBuilder()
        val shadows = StaticShadowMeshBuilder()
        val m = FloatArray(16)

        // Silo bunker static contact shadow
        val siloGy = TerrainHeightfield.getHeight(TerrainHeightfield.SILO_X, TerrainHeightfield.SILO_Z)
        shadows.addShadowDisc(shadowDiscRaw, TerrainHeightfield.SILO_X, siloGy, TerrainHeightfield.SILO_Z, 5.2f, 0.52f)

        for (prop in props) {
            // 1. Bake static contact shadow(s) for this prop
            when (prop.kind) {
                PropKind.SKYSCRAPER,
                PropKind.ART_DECO_TOWER,
                PropKind.PAGODA_MEGATOWER,
                PropKind.GOTHIC_CITADEL,
                PropKind.HAUSSMANN_BLOCK,
                PropKind.OBELISK_SPIRE,
                PropKind.FORTRESS_DOME,
                PropKind.PYRAMID_MONUMENT,
                -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, maxOf(prop.scaleX, prop.scaleZ) * 0.96f, 0.54f)
                }

                PropKind.BRIDGE_ARCH,
                PropKind.SUSPENSION_BRIDGE,
                PropKind.STONE_ARCH_BRIDGE,
                PropKind.MONORAIL_VIADUCT,
                -> {
                    val rad = Math.toRadians(prop.yawDeg.toDouble()).toFloat()
                    val cx = cos(rad) * 13.5f * prop.scaleX
                    val sz = -sin(rad) * 13.5f * prop.scaleX
                    val lx = prop.x - cx
                    val lz = prop.z - sz
                    val rx = prop.x + cx
                    val rz = prop.z + sz
                    shadows.addShadowDisc(shadowDiscRaw, lx, TerrainHeightfield.getHeight(lx, lz), lz, 3.2f, 0.50f)
                    shadows.addShadowDisc(shadowDiscRaw, rx, TerrainHeightfield.getHeight(rx, rz), rz, 3.2f, 0.50f)
                }

                PropKind.STREET_PYLON -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, 1.05f, 0.40f)
                }

                PropKind.INDUSTRIAL_STACK -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, 2.6f, 0.52f)
                }

                PropKind.RADAR_TOWER -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, 2.2f, 0.48f)
                }

                PropKind.EMPIRE_SPIRE -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, maxOf(prop.scaleX, prop.scaleZ) * 0.92f, 0.56f)
                }

                PropKind.TOKYO_TOWER, PropKind.EIFFEL_TOWER -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, maxOf(prop.scaleX, prop.scaleZ) * 0.85f, 0.52f)
                }

                PropKind.BIG_BEN_TOWER -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, maxOf(prop.scaleX, prop.scaleZ) * 0.88f, 0.54f)
                }

                else -> {
                    shadows.addShadowDisc(shadowDiscRaw, prop.x, prop.y, prop.z, maxOf(prop.scaleX, prop.scaleZ) * 1.15f, 0.48f)
                }
            }

            // 2. Bake static PBR geometry into the matching texture bucket (texCliff or texArmor)
            when (prop.kind) {
                PropKind.SKYSCRAPER -> {
                    bakeSkyscraperStatic(cliff, m, prop, map)
                }

                PropKind.ART_DECO_TOWER -> {
                    bakeArtDecoTowerStatic(cliff, m, prop, map)
                }

                PropKind.PAGODA_MEGATOWER -> {
                    bakePagodaMegatowerStatic(cliff, m, prop, map)
                }

                PropKind.GOTHIC_CITADEL -> {
                    bakeGothicCitadelStatic(cliff, m, prop, map)
                }

                PropKind.HAUSSMANN_BLOCK -> {
                    bakeHaussmannBlockStatic(cliff, m, prop, map)
                }

                PropKind.OBELISK_SPIRE -> {
                    bakeObeliskSpireStatic(cliff, m, prop, map)
                }

                PropKind.FORTRESS_DOME -> {
                    bakeFortressDomeStatic(cliff, m, prop, map)
                }

                PropKind.PYRAMID_MONUMENT -> {
                    bakePyramidMonumentStatic(cliff, m, prop, map)
                }

                PropKind.BOULDER -> {
                    BakedTransformMatrix.setTransform(
                        m,
                        prop.x,
                        prop.y + prop.scaleY * 0.32f,
                        prop.z,
                        prop.yawDeg,
                        prop.scaleX,
                        prop.scaleY,
                        prop.scaleZ,
                    )
                    cliff.addPart(boulderRaw, m, map.boulderR, map.boulderG, map.boulderB, 0f, 0f, 0f, 0.05f, 0.88f, 0.92f)
                }

                PropKind.CRYSTAL_SPIRE -> {
                    bakeCrystalSpireStatic(cliff, m, prop)
                }

                PropKind.LAVA_VENT -> {
                    Unit
                }

                // Both sub-parts pulse with worldTime; drawn dynamically
                PropKind.ANCIENT_RUIN -> {
                    bakeAncientRuinStatic(cliff, m, prop)
                }

                PropKind.RADAR_TOWER -> {
                    bakeRadarTowerStatic(armor, m, prop)
                }

                PropKind.BRIDGE_ARCH -> {
                    bakeBridgeArchStatic(armor, m, prop, map)
                }

                PropKind.SUSPENSION_BRIDGE -> {
                    bakeSuspensionBridgeStatic(armor, m, prop, map)
                }

                PropKind.STONE_ARCH_BRIDGE -> {
                    bakeStoneArchBridgeStatic(armor, m, prop, map)
                }

                PropKind.MONORAIL_VIADUCT -> {
                    bakeMonorailViaductStatic(armor, m, prop, map)
                }

                PropKind.STREET_PYLON -> {
                    bakeStreetPylonStatic(armor, m, prop, map)
                }

                PropKind.INDUSTRIAL_STACK -> {
                    bakeIndustrialStackStatic(armor, m, prop)
                }

                PropKind.EMPIRE_SPIRE -> {
                    bakeEmpireSpireStatic(cliff, m, prop, map)
                }

                PropKind.BIG_BEN_TOWER -> {
                    bakeBigBenTowerStatic(cliff, m, prop, map)
                }

                PropKind.TOKYO_TOWER -> {
                    bakeTokyoTowerStatic(armor, m, prop)
                }

                PropKind.EIFFEL_TOWER -> {
                    bakeEiffelTowerStatic(armor, m, prop)
                }
            }
        }

        return BakedSceneryResult(cliff, armor, shadows)
    }

    /** Counts the remaining time-dependent scenery draw calls issued per frame in drawEntitiesPass. */
    fun countDynamicSceneryDrawCalls(props: List<CanyonProp>): Int {
        var count = 0
        for (prop in props) {
            count +=
                when (prop.kind) {
                    PropKind.SKYSCRAPER,
                    PropKind.ART_DECO_TOWER,
                    PropKind.PAGODA_MEGATOWER,
                    PropKind.GOTHIC_CITADEL,
                    PropKind.HAUSSMANN_BLOCK,
                    PropKind.OBELISK_SPIRE,
                    PropKind.FORTRESS_DOME,
                    PropKind.PYRAMID_MONUMENT,
                    -> 1

                    // Rooftop blinking beacon
                    PropKind.BRIDGE_ARCH,
                    PropKind.SUSPENSION_BRIDGE,
                    PropKind.STONE_ARCH_BRIDGE,
                    PropKind.MONORAIL_VIADUCT,
                    -> 2

                    // 2 pier beacons
                    PropKind.INDUSTRIAL_STACK -> 2

                    // Hazard ring + exhaust crown
                    PropKind.LAVA_VENT -> 2

                    // Pulsing basalt cone + magma core
                    PropKind.ANCIENT_RUIN -> 1

                    // Pulsing emerald rune band
                    PropKind.RADAR_TOWER -> 2

                    // Spinning radar dish + blinking beacon
                    PropKind.EMPIRE_SPIRE -> 1

                    // Pulsing summit beacon (structure baked)
                    PropKind.BIG_BEN_TOWER -> 2

                    // Pulsing clock chamber + finial beacon (structure baked)
                    PropKind.TOKYO_TOWER -> 1

                    // Blinking summit beacon (structure baked)
                    PropKind.EIFFEL_TOWER -> 1

                    // Pulsing summit searchlight beacon (structure baked)
                    PropKind.BOULDER -> 0

                    PropKind.CRYSTAL_SPIRE -> 0

                    PropKind.STREET_PYLON -> 0
                }
        }
        return count
    }

    /** Counts the dynamic scenery draw calls still issued during the directional shadow depth pass. */
    fun countShadowDynamicSceneryDrawCalls(props: List<CanyonProp>): Int {
        var count = 0
        for (prop in props) {
            count +=
                when (prop.kind) {
                    PropKind.LAVA_VENT -> 1

                    // Solid basalt cone (magma core skipped in shadow pass)
                    PropKind.RADAR_TOWER -> 1

                    // Solid spinning radar dish bar (warning beacon skipped in shadow pass)
                    PropKind.BIG_BEN_TOWER -> 1

                    // Pulsing solid clock chamber (finial beacon skipped in shadow pass)
                    else -> 0
                }
        }
        return count
    }

    /** Counts the original unbatched scenery + static prop/silo shadow draw calls prior to baking. */
    fun countUnbatchedSceneryAndShadowDrawCalls(props: List<CanyonProp>): Int {
        var entityCalls = 0
        var shadowCalls = 1 // Silo bunker shadow
        for (prop in props) {
            entityCalls +=
                when (prop.kind) {
                    PropKind.SKYSCRAPER -> 7
                    PropKind.ART_DECO_TOWER -> 8
                    PropKind.PAGODA_MEGATOWER -> 8
                    PropKind.GOTHIC_CITADEL -> 8
                    PropKind.HAUSSMANN_BLOCK -> 7
                    PropKind.OBELISK_SPIRE -> 6
                    PropKind.FORTRESS_DOME -> 8
                    PropKind.PYRAMID_MONUMENT -> 6
                    PropKind.BOULDER -> 1
                    PropKind.CRYSTAL_SPIRE -> 3
                    PropKind.LAVA_VENT -> 2
                    PropKind.ANCIENT_RUIN -> 3
                    PropKind.RADAR_TOWER -> 4
                    PropKind.BRIDGE_ARCH -> 9
                    PropKind.SUSPENSION_BRIDGE -> 11
                    PropKind.STONE_ARCH_BRIDGE -> 10
                    PropKind.MONORAIL_VIADUCT -> 9
                    PropKind.STREET_PYLON -> 4
                    PropKind.INDUSTRIAL_STACK -> 4
                    PropKind.EMPIRE_SPIRE -> 8
                    PropKind.BIG_BEN_TOWER -> 8
                    PropKind.TOKYO_TOWER -> 8
                    PropKind.EIFFEL_TOWER -> 8
                }
            shadowCalls +=
                if (prop.kind == PropKind.BRIDGE_ARCH ||
                    prop.kind == PropKind.SUSPENSION_BRIDGE ||
                    prop.kind == PropKind.STONE_ARCH_BRIDGE ||
                    prop.kind == PropKind.MONORAIL_VIADUCT
                ) {
                    2
                } else {
                    1
                }
        }
        return entityCalls + shadowCalls
    }

    private fun buildingFacadeSeed(prop: CanyonProp): Float = prop.accentVariant.toFloat() + prop.x * 0.37f + prop.z * 0.19f

    private fun bakeSkyscraperStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        val (br, bg, bb) =
            when (map) {
                BattleMap.NEW_YORK -> Triple(0.36f, 0.43f, 0.54f)
                BattleMap.TOKYO -> Triple(0.32f, 0.34f, 0.46f)
                BattleMap.LONDON -> Triple(0.46f, 0.44f, 0.42f)
                BattleMap.PARIS -> Triple(0.76f, 0.72f, 0.64f)
                else -> Triple(0.30f, 0.36f, 0.48f)
            }

        // 1. Wide reinforced ground podium
        val podiumH = h * 0.16f
        BakedTransformMatrix.setTransform(m, x, y + podiumH * 0.5f, z, prop.yawDeg, w * 1.14f, podiumH, d * 1.14f)
        out.addPart(boxRaw, m, br * 0.62f, bg * 0.62f, bb * 0.64f, 0f, 0f, 0f, 0.55f, 0.52f, 0.72f)

        // 2. Main illuminated glass-and-steel skyscraper shaft
        val shaftH = h * 0.68f
        val shaftCenterY = y + podiumH + shaftH * 0.5f
        BakedTransformMatrix.setTransform(m, x, shaftCenterY, z, prop.yawDeg, w, shaftH, d)
        out.addPart(
            boxRaw,
            m,
            br,
            bg,
            bb,
            nr * 0.05f,
            ng * 0.05f,
            nb * 0.06f,
            0.78f,
            0.12f,
            0f,
            facadeCols = maxOf(4f, w * 1.35f),
            facadeRows = maxOf(6f, shaftH * 0.90f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )

        // 3. Stepped upper crown penthouse
        val crownH = h * 0.18f
        val crownCenterY = y + podiumH + shaftH + crownH * 0.5f
        BakedTransformMatrix.setTransform(m, x, crownCenterY, z, prop.yawDeg, w * 0.68f, crownH, d * 0.68f)
        out.addPart(
            boxRaw,
            m,
            br * 0.78f,
            bg * 0.78f,
            bb * 0.82f,
            nr * 0.04f,
            ng * 0.04f,
            nb * 0.05f,
            0.82f,
            0.12f,
            0f,
            facadeCols = maxOf(3f, w * 0.92f),
            facadeRows = maxOf(2f, crownH * 0.85f),
            facadeSeed = buildingSeed + 11.3f,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )

        // 4. Twin glowing neon architectural trim bands
        val bandY1 = y + podiumH + shaftH * 0.52f
        BakedTransformMatrix.setTransform(m, x, bandY1, z, prop.yawDeg, w * 1.04f, 0.34f, d * 1.04f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.1f, ng * 2.1f, nb * 2.1f, 0.2f, 0.2f, 0f)

        val bandY2 = y + podiumH + shaftH + crownH * 0.82f
        BakedTransformMatrix.setTransform(m, x, bandY2, z, prop.yawDeg, w * 0.74f, 0.38f, d * 0.74f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.5f, ng * 2.5f, nb * 2.5f, 0.2f, 0.2f, 0f)

        // 5. Tall rooftop communications spire (blinking beacon stays dynamic)
        val spireBaseY = y + podiumH + shaftH + crownH
        val spireH = 3.2f + (prop.accentVariant % 3) * 1.4f
        BakedTransformMatrix.setTransform(m, x, spireBaseY + spireH * 0.5f, z, 0f, 0.24f, spireH, 0.24f)
        out.addPart(cylRaw, m, 0.55f, 0.58f, 0.64f, 0f, 0f, 0f, 0.9f, 0.25f, 0.3f)
    }

    private fun bakeCrystalSpireStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val h = prop.scaleY
        val w = prop.scaleX

        // Central towering glacial crystal shard
        BakedTransformMatrix.setIdentity(m)
        BakedTransformMatrix.translate(m, x, y + h * 0.46f, z)
        BakedTransformMatrix.rotateY(m, prop.yawDeg)
        BakedTransformMatrix.rotateX(m, 6f)
        BakedTransformMatrix.scale(m, w, h, prop.scaleZ)
        out.addPart(coneRaw, m, 0.68f, 0.90f, 1.0f, 0.12f, 0.45f, 0.68f, 0.45f, 0.14f, 0.55f)

        // Twin angled flanking crystal shards
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setIdentity(m)
            BakedTransformMatrix.translate(m, x + side * w * 0.52f, y + h * 0.28f, z + side * 0.35f)
            BakedTransformMatrix.rotateY(m, prop.yawDeg + side * 38f)
            BakedTransformMatrix.rotateZ(m, side * 22f)
            BakedTransformMatrix.scale(m, w * 0.58f, h * 0.64f, prop.scaleZ * 0.58f)
            out.addPart(coneRaw, m, 0.58f, 0.84f, 0.98f, 0.10f, 0.38f, 0.62f, 0.45f, 0.16f, 0.50f)
        }
    }

    private fun bakeAncientRuinStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        // Mossy stepped stone plinth
        BakedTransformMatrix.setTransform(m, x, y + 0.55f, z, prop.yawDeg, w * 1.25f, 1.1f, d * 1.25f)
        out.addPart(boxRaw, m, 0.36f, 0.48f, 0.34f, 0f, 0f, 0f, 0.08f, 0.88f, 0.94f)
        // Carved stone obelisk monolith (glowing bio-rune band stays dynamic)
        BakedTransformMatrix.setTransform(m, x, y + 1.0f + h * 0.44f, z, prop.yawDeg, w * 0.78f, h * 0.88f, d * 0.78f)
        out.addPart(armoredHullRaw, m, 0.40f, 0.52f, 0.38f, 0.02f, 0.12f, 0.06f, 0.12f, 0.84f, 0.95f)
    }

    private fun bakeRadarTowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        // Concrete base
        BakedTransformMatrix.setTransform(m, x, y + 0.5f, z, prop.yawDeg, 2.4f, 1.0f, 2.4f)
        out.addPart(armoredHullRaw, m, 0.34f, 0.35f, 0.38f, 0f, 0f, 0f, 0.4f, 0.72f, 0.85f)
        // Tall tapered pylon (spinning dish + beacon stay dynamic)
        BakedTransformMatrix.setTransform(m, x, y + 3.4f, z, prop.yawDeg, 0.95f, 5.2f, 0.95f)
        out.addPart(armoredHullRaw, m, 0.28f, 0.30f, 0.34f, 0f, 0f, 0f, 0.78f, 0.42f, 0.9f)
    }

    private fun bakeBridgeArchStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val halfSpan = 13.5f * prop.scaleX
        val deckH = 10.5f * prop.scaleY
        val towerH = 18.5f * prop.scaleY
        val rad = Math.toRadians(prop.yawDeg.toDouble()).toFloat()
        val cosA = cos(rad)
        val sinA = sin(rad)
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)

        val (pr, pg, pb) =
            when (prop.accentVariant) {
                1 -> Triple(0.84f, 0.20f, 0.18f)
                2 -> Triple(0.90f, 0.86f, 0.78f)
                3 -> Triple(0.32f, 0.30f, 0.28f)
                else -> Triple(0.28f, 0.34f, 0.44f)
            }

        // Twin monumental bridge piers (beacons atop piers stay dynamic)
        for (side in floatArrayOf(-1f, 1f)) {
            val px = x + cosA * side * halfSpan
            val pz = z - sinA * side * halfSpan
            BakedTransformMatrix.setTransform(m, px, y + 1.4f, pz, prop.yawDeg, 3.2f, 2.8f, 3.6f * prop.scaleZ)
            out.addPart(armoredHullRaw, m, 0.30f, 0.32f, 0.36f, 0f, 0f, 0f, 0.55f, 0.55f, 0.85f)

            BakedTransformMatrix.setTransform(m, px, y + towerH * 0.5f, pz, prop.yawDeg, 1.85f, towerH, 2.2f * prop.scaleZ)
            out.addPart(boxRaw, m, pr, pg, pb, nr * 0.08f, ng * 0.08f, nb * 0.08f, 0.82f, 0.30f, 0.72f)
        }

        // Elevated highway / skybridge main deck
        val fullSpan = halfSpan * 2.18f
        BakedTransformMatrix.setTransform(m, x, y + deckH, z, prop.yawDeg, fullSpan, 1.35f, 3.4f * prop.scaleZ)
        out.addPart(boxRaw, m, pr * 0.78f, pg * 0.78f, pb * 0.80f, 0f, 0f, 0f, 0.78f, 0.34f, 0.80f)

        // Upper suspension portal crossbar
        BakedTransformMatrix.setTransform(m, x, y + towerH * 0.86f, z, prop.yawDeg, halfSpan * 2.02f, 0.95f, 1.35f * prop.scaleZ)
        out.addPart(boxRaw, m, pr, pg, pb, nr * 0.14f, ng * 0.14f, nb * 0.14f, 0.84f, 0.28f, 0.70f)

        // Glowing neon underside & parapet light strip
        BakedTransformMatrix.setTransform(m, x, y + deckH - 0.78f, z, prop.yawDeg, fullSpan * 0.96f, 0.30f, 3.55f * prop.scaleZ)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.4f, ng * 2.4f, nb * 2.4f, 0.2f, 0.2f, 0f)
    }

    private fun bakeStreetPylonStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val h = 5.4f * prop.scaleY
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val rad = Math.toRadians(prop.yawDeg.toDouble()).toFloat()
        val fwdX = sin(rad)
        val fwdZ = cos(rad)

        BakedTransformMatrix.setTransform(m, x, y + 0.35f, z, prop.yawDeg, 0.72f, 0.70f, 0.72f)
        out.addPart(armoredHullRaw, m, 0.24f, 0.26f, 0.30f, 0f, 0f, 0f, 0.75f, 0.42f, 0.8f)

        BakedTransformMatrix.setTransform(m, x, y + h * 0.5f, z, 0f, 0.26f, h, 0.26f)
        out.addPart(cylRaw, m, 0.28f, 0.30f, 0.36f, 0f, 0f, 0f, 0.86f, 0.30f, 0.6f)

        BakedTransformMatrix.setTransform(m, x + fwdX * 1.05f, y + h - 0.15f, z + fwdZ * 1.05f, prop.yawDeg, 0.22f, 0.20f, 2.2f)
        out.addPart(boxRaw, m, 0.30f, 0.32f, 0.38f, 0f, 0f, 0f, 0.86f, 0.30f, 0.5f)

        BakedTransformMatrix.setTransform(m, x + fwdX * 1.95f, y + h - 0.30f, z + fwdZ * 1.95f, prop.yawDeg, 0.52f, 0.24f, 0.92f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 3.0f, ng * 3.0f, nb * 3.0f, 0.1f, 0.2f, 0f)
    }

    private fun bakeIndustrialStackStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val h = 11.5f * prop.scaleY
        // Heavy concrete furnace base
        BakedTransformMatrix.setTransform(m, x, y + 1.6f, z, prop.yawDeg, 3.8f * prop.scaleX, 3.2f, 3.8f * prop.scaleZ)
        out.addPart(armoredHullRaw, m, 0.28f, 0.26f, 0.25f, 0f, 0f, 0f, 0.70f, 0.52f, 0.90f)
        // Main chimney stack (pulsing hazard ring + molten exhaust crown stay dynamic)
        BakedTransformMatrix.setTransform(m, x, y + 2.4f + h * 0.5f, z, 0f, 1.55f * prop.scaleX, h, 1.55f * prop.scaleZ)
        out.addPart(cylRaw, m, 0.26f, 0.24f, 0.23f, 0.15f, 0.05f, 0.02f, 0.82f, 0.45f, 0.85f)
    }

    /** New York: 3-tier Art Deco setback tower with vertical pilasters and needle spire. */
    private fun bakeArtDecoTowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Tier 1 limestone/steel base
        val t1H = h * 0.34f
        BakedTransformMatrix.setTransform(m, x, y + t1H * 0.5f, z, prop.yawDeg, w * 1.15f, t1H, d * 1.15f)
        out.addPart(
            boxRaw,
            m,
            0.34f,
            0.40f,
            0.50f,
            nr * 0.04f,
            ng * 0.04f,
            nb * 0.05f,
            0.72f,
            0.14f,
            0f,
            facadeCols = maxOf(4f, w * 1.30f),
            facadeRows = maxOf(4f, t1H * 0.85f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Tier 2 mid setback
        val t2H = h * 0.34f
        BakedTransformMatrix.setTransform(m, x, y + t1H + t2H * 0.5f, z, prop.yawDeg, w * 0.84f, t2H, d * 0.84f)
        out.addPart(
            boxRaw,
            m,
            0.42f,
            0.48f,
            0.58f,
            nr * 0.05f,
            ng * 0.05f,
            nb * 0.06f,
            0.80f,
            0.12f,
            0f,
            facadeCols = maxOf(3f, w * 1.05f),
            facadeRows = maxOf(4f, t2H * 0.85f),
            facadeSeed = buildingSeed + 7.1f,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Tier 3 narrow upper crown
        val t3H = h * 0.22f
        BakedTransformMatrix.setTransform(m, x, y + t1H + t2H + t3H * 0.5f, z, prop.yawDeg, w * 0.56f, t3H, d * 0.56f)
        out.addPart(
            boxRaw,
            m,
            0.52f,
            0.58f,
            0.66f,
            nr * 0.06f,
            ng * 0.06f,
            nb * 0.08f,
            0.86f,
            0.12f,
            0f,
            facadeCols = maxOf(2f, w * 0.75f),
            facadeRows = maxOf(3f, t3H * 0.85f),
            facadeSeed = buildingSeed + 14.2f,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Art Deco illuminated setback trim rings (2)
        BakedTransformMatrix.setTransform(m, x, y + t1H, z, prop.yawDeg, w * 1.18f, 0.32f, d * 1.18f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 1.9f, ng * 1.9f, nb * 1.9f, 0.2f, 0.2f, 0f)
        BakedTransformMatrix.setTransform(m, x, y + t1H + t2H, z, prop.yawDeg, w * 0.88f, 0.32f, d * 0.88f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.2f, ng * 2.2f, nb * 2.2f, 0.2f, 0.2f, 0f)
        // Tapered Art Deco crown cap & tall broadcast spire
        val capY = y + t1H + t2H + t3H
        BakedTransformMatrix.setTransform(m, x, capY + h * 0.06f, z, prop.yawDeg, w * 0.48f, h * 0.12f, d * 0.48f)
        out.addPart(coneRaw, m, 0.62f, 0.68f, 0.76f, nr * 0.3f, ng * 0.3f, nb * 0.35f, 0.90f, 0.20f, 0.75f)
        BakedTransformMatrix.setTransform(m, x, capY + h * 0.12f + 2.4f, z, 0f, 0.22f, 4.8f, 0.22f)
        out.addPart(cylRaw, m, 0.72f, 0.76f, 0.82f, 0f, 0f, 0f, 0.92f, 0.20f, 0.4f)
    }

    /** Tokyo: Tiered cyber-pagoda megatower with flared eaves and side neon holo-billboards. */
    private fun bakePagodaMegatowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Core sleek dark tower shaft
        BakedTransformMatrix.setTransform(m, x, y + h * 0.46f, z, prop.yawDeg, w * 0.88f, h * 0.92f, d * 0.88f)
        out.addPart(
            boxRaw,
            m,
            0.20f,
            0.22f,
            0.30f,
            nr * 0.05f,
            ng * 0.04f,
            nb * 0.06f,
            0.82f,
            0.12f,
            0f,
            facadeCols = maxOf(4f, w * 1.25f),
            facadeRows = maxOf(6f, h * 0.85f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // 3 Flared pagoda overhang eaves
        for (tier in 0..2) {
            val eaveY = y + h * (0.28f + tier * 0.28f)
            val eaveScale = 1.32f - tier * 0.14f
            BakedTransformMatrix.setTransform(m, x, eaveY, z, prop.yawDeg, w * eaveScale, 0.55f, d * eaveScale)
            out.addPart(armoredHullRaw, m, 0.18f, 0.16f, 0.24f, nr * 0.35f, ng * 0.22f, nb * 0.28f, 0.75f, 0.32f, 0.80f)
        }
        // Twin vertical neon holo-billboard fins on opposing sides
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setTransform(m, x + side * w * 0.56f, y + h * 0.52f, z, prop.yawDeg, 0.26f, h * 0.48f, d * 0.58f)
            out.addPart(boxRaw, m, nr, ng, nb, nr * 2.4f, ng * 2.2f, nb * 2.4f, 0.15f, 0.2f, 0f)
        }
        // Crown pagoda spire roof
        BakedTransformMatrix.setTransform(m, x, y + h * 0.98f, z, prop.yawDeg, w * 0.78f, h * 0.14f, d * 0.78f)
        out.addPart(coneRaw, m, 0.82f, 0.26f, 0.18f, nr * 0.4f, ng * 0.2f, nb * 0.15f, 0.65f, 0.32f, 0.75f)
    }

    /** London: Neo-Gothic stone buttressed citadel with pitched slate roof & corner pinnacles. */
    private fun bakeGothicCitadelStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Heavy stone Gothic nave body
        val bodyH = h * 0.74f
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.5f, z, prop.yawDeg, w, bodyH, d)
        out.addPart(
            boxRaw,
            m,
            0.48f,
            0.45f,
            0.41f,
            nr * 0.04f,
            ng * 0.04f,
            nb * 0.03f,
            0.35f,
            0.16f,
            0f,
            facadeCols = maxOf(4f, w * 1.10f),
            facadeRows = maxOf(5f, bodyH * 0.80f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Twin protruding Gothic buttress wings
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setTransform(
                m,
                x + side * w * 0.52f,
                y + bodyH * 0.42f,
                z,
                prop.yawDeg,
                w * 0.28f,
                bodyH * 0.84f,
                d * 0.42f,
            )
            out.addPart(armoredHullRaw, m, 0.42f, 0.40f, 0.36f, 0f, 0f, 0f, 0.32f, 0.68f, 0.88f)
        }
        // Central steep Gothic spire roof
        BakedTransformMatrix.setTransform(m, x, y + bodyH + h * 0.16f, z, prop.yawDeg, w * 0.82f, h * 0.32f, d * 0.82f)
        out.addPart(coneRaw, m, 0.24f, 0.28f, 0.32f, 0f, 0f, 0f, 0.55f, 0.44f, 0.82f)
        // Twin corner turret pinnacles
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setTransform(m, x + side * w * 0.42f, y + bodyH + h * 0.10f, z, 0f, 0.62f, h * 0.22f, 0.62f)
            out.addPart(coneRaw, m, 0.34f, 0.32f, 0.30f, nr * 0.25f, ng * 0.22f, nb * 0.12f, 0.50f, 0.48f, 0.72f)
        }
        // Illuminated Gothic clock/rose window band
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.76f, z, prop.yawDeg, w * 1.03f, 0.48f, d * 1.03f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 1.8f, ng * 1.6f, nb * 1.1f, 0.2f, 0.2f, 0f)
    }

    /** Paris: Cream limestone Haussmann block with lower colonnade, mansard roof, and corner rotunda dome. */
    private fun bakeHaussmannBlockStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Cream stone Haussmann main facade
        val bodyH = h * 0.68f
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.5f, z, prop.yawDeg, w * 1.08f, bodyH, d * 1.08f)
        out.addPart(
            boxRaw,
            m,
            0.82f,
            0.78f,
            0.70f,
            nr * 0.04f,
            ng * 0.04f,
            nb * 0.03f,
            0.25f,
            0.16f,
            0f,
            facadeCols = maxOf(4f, w * 1.20f),
            facadeRows = maxOf(4f, bodyH * 0.78f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Sloped zinc-blue mansard roof
        val mansardH = h * 0.20f
        BakedTransformMatrix.setTransform(m, x, y + bodyH + mansardH * 0.5f, z, prop.yawDeg, w * 0.94f, mansardH, d * 0.94f)
        out.addPart(armoredHullRaw, m, 0.28f, 0.34f, 0.42f, 0f, 0f, 0f, 0.58f, 0.40f, 0.85f)
        // Cylindrical Parisian corner rotunda & cupola dome
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.55f, z + d * 0.36f, 0f, w * 0.52f, bodyH * 1.12f, w * 0.52f)
        out.addPart(cylRaw, m, 0.85f, 0.81f, 0.73f, 0f, 0f, 0f, 0.28f, 0.55f, 0.88f)
        BakedTransformMatrix.setTransform(m, x, y + bodyH + mansardH + 0.6f, z + d * 0.36f, 0f, w * 0.56f, mansardH * 1.1f, w * 0.56f)
        out.addPart(coneRaw, m, 0.30f, 0.44f, 0.48f, nr * 0.2f, ng * 0.2f, nb * 0.15f, 0.64f, 0.36f, 0.75f)
        // Warm wrought-iron golden balcony light trim
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.84f, z, prop.yawDeg, w * 1.14f, 0.34f, d * 1.14f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 1.9f, ng * 1.7f, nb * 1.1f, 0.2f, 0.2f, 0f)
        // Ornate ground cornice
        BakedTransformMatrix.setTransform(m, x, y + bodyH * 0.26f, z, prop.yawDeg, w * 1.14f, 0.30f, d * 1.14f)
        out.addPart(boxRaw, m, 0.72f, 0.68f, 0.60f, 0f, 0f, 0f, 0.3f, 0.6f, 0.8f)
    }

    /** Cairo: Stepped sandstone ziggurat podium crowned by a gilded obelisk monolith. */
    private fun bakeObeliskSpireStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Stepped sandstone ziggurat base (2 tiers)
        val base1H = h * 0.26f
        BakedTransformMatrix.setTransform(m, x, y + base1H * 0.5f, z, prop.yawDeg, w * 1.24f, base1H, d * 1.24f)
        out.addPart(armoredHullRaw, m, 0.78f, 0.64f, 0.44f, 0f, 0f, 0f, 0.18f, 0.76f, 0.92f)
        val base2H = h * 0.22f
        BakedTransformMatrix.setTransform(m, x, y + base1H + base2H * 0.5f, z, prop.yawDeg, w * 0.90f, base2H, d * 0.90f)
        out.addPart(armoredHullRaw, m, 0.84f, 0.70f, 0.48f, 0f, 0f, 0f, 0.20f, 0.72f, 0.90f)
        // Tall tapering obelisk shaft
        val shaftH = h * 0.44f
        val shaftY = y + base1H + base2H
        BakedTransformMatrix.setTransform(m, x, shaftY + shaftH * 0.5f, z, prop.yawDeg, w * 0.46f, shaftH, d * 0.46f)
        out.addPart(
            boxRaw,
            m,
            0.88f,
            0.74f,
            0.52f,
            nr * 0.05f,
            ng * 0.04f,
            nb * 0.02f,
            0.28f,
            0.16f,
            0f,
            facadeCols = maxOf(2f, w * 0.75f),
            facadeRows = maxOf(4f, shaftH * 0.75f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Gilded solar pyramidion tip
        BakedTransformMatrix.setTransform(m, x, shaftY + shaftH + h * 0.08f, z, prop.yawDeg, w * 0.52f, h * 0.16f, d * 0.52f)
        out.addPart(coneRaw, m, 1.0f, 0.82f, 0.28f, nr * 1.4f, ng * 1.1f, nb * 0.35f, 0.88f, 0.22f, 0.60f)
        // Glowing solar hieroglyph collar
        BakedTransformMatrix.setTransform(m, x, shaftY + 0.3f, z, prop.yawDeg, w * 0.94f, 0.34f, d * 0.94f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.2f, ng * 1.7f, nb * 0.5f, 0.2f, 0.2f, 0f)
    }

    /** Cairo hero landmark: Colossal stepped Great Solar Pyramid monument. */
    private fun bakePyramidMonumentStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)

        // 4 monumental stepped pyramid tiers
        for (tier in 0..3) {
            val frac = 1f - tier * 0.22f
            val tierH = h * 0.22f
            val tierY = y + tier * tierH + tierH * 0.5f
            BakedTransformMatrix.setTransform(m, x, tierY, z, prop.yawDeg, w * frac, tierH, d * frac)
            out.addPart(armoredHullRaw, m, 0.82f - tier * 0.03f, 0.66f - tier * 0.03f, 0.42f, 0f, 0f, 0f, 0.22f, 0.72f, 0.95f)
        }
        // Incandescent gilded solar capstone
        BakedTransformMatrix.setTransform(m, x, y + h * 0.96f, z, prop.yawDeg, w * 0.22f, h * 0.22f, d * 0.22f)
        out.addPart(coneRaw, m, 1.0f, 0.84f, 0.26f, nr * 2.4f, ng * 1.8f, nb * 0.5f, 0.92f, 0.18f, 0.50f)
    }

    /** Neo-Moscow: Brutalist fortress bastion topped with cylindrical citadel towers and onion-dome spires. */
    private fun bakeFortressDomeStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Heavy armored crimson-brick fortress bastion base
        val baseH = h * 0.46f
        BakedTransformMatrix.setTransform(m, x, y + baseH * 0.5f, z, prop.yawDeg, w * 1.16f, baseH, d * 1.16f)
        out.addPart(armoredHullRaw, m, 0.46f, 0.24f, 0.26f, 0f, 0f, 0f, 0.45f, 0.56f, 0.94f)
        // Central cylindrical fortress drum tower
        val drumH = h * 0.34f
        BakedTransformMatrix.setTransform(m, x, y + baseH + drumH * 0.5f, z, 0f, w * 0.64f, drumH, w * 0.64f)
        out.addPart(
            cylRaw,
            m,
            0.58f,
            0.56f,
            0.60f,
            nr * 0.04f,
            ng * 0.02f,
            nb * 0.02f,
            0.52f,
            0.16f,
            0f,
            facadeCols = maxOf(6f, w * 1.60f),
            facadeRows = maxOf(4f, drumH * 0.78f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )
        // Onion-dome bulb + spire needle
        val domeBaseY = y + baseH + drumH
        BakedTransformMatrix.setTransform(m, x, domeBaseY + h * 0.08f, z, 0f, w * 0.74f, h * 0.15f, w * 0.74f)
        out.addPart(armoredHullRaw, m, 0.88f, 0.72f, 0.26f, nr * 0.45f, ng * 0.22f, nb * 0.12f, 0.88f, 0.24f, 0.70f)
        BakedTransformMatrix.setTransform(m, x, domeBaseY + h * 0.20f, z, 0f, w * 0.46f, h * 0.16f, w * 0.46f)
        out.addPart(coneRaw, m, 0.94f, 0.78f, 0.30f, nr * 0.55f, ng * 0.25f, nb * 0.12f, 0.90f, 0.22f, 0.65f)
        // Twin flanking miniature fortress turrets
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setTransform(
                m,
                x + side * w * 0.48f,
                y + baseH + drumH * 0.35f,
                z,
                0f,
                w * 0.28f,
                drumH * 0.70f,
                w * 0.28f,
            )
            out.addPart(cylRaw, m, 0.42f, 0.26f, 0.28f, 0f, 0f, 0f, 0.50f, 0.50f, 0.85f)
        }
        // Glowing red fortress beacon ring
        BakedTransformMatrix.setTransform(m, x, y + baseH, z, prop.yawDeg, w * 1.20f, 0.36f, d * 1.20f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.2f, ng * 1.2f, nb * 1.2f, 0.2f, 0.2f, 0f)
    }

    /** New York & London: Twin-tower suspension bridge with angled cable stays and high cross-walkway. */
    private fun bakeSuspensionBridgeStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        bakeBridgeArchStatic(out, m, prop, map)
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val halfSpan = 13.5f * prop.scaleX
        val towerH = 18.5f * prop.scaleY
        val deckH = 10.5f * prop.scaleY
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        // Angled suspension cables descending from twin towers to center span
        for (side in floatArrayOf(-1f, 1f)) {
            BakedTransformMatrix.setIdentity(m)
            BakedTransformMatrix.translate(m, x + side * halfSpan * 0.52f, y + (towerH + deckH) * 0.48f, z)
            BakedTransformMatrix.rotateY(m, prop.yawDeg)
            BakedTransformMatrix.rotateZ(m, side * 32f)
            BakedTransformMatrix.scale(m, 0.36f, halfSpan * 1.02f, 0.36f)
            out.addPart(cylRaw, m, 0.65f, 0.70f, 0.78f, nr * 0.35f, ng * 0.35f, nb * 0.35f, 0.88f, 0.25f, 0.6f)
        }
    }

    /** Paris & Cairo: Ornate triple-arch masonry stone bridge / colonnade aqueduct. */
    private fun bakeStoneArchBridgeStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val halfSpan = 13.5f * prop.scaleX
        val deckH = 9.2f * prop.scaleY
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val isSandstone = map == BattleMap.CAIRO
        val sr = if (isSandstone) 0.84f else 0.80f
        val sg = if (isSandstone) 0.68f else 0.76f
        val sb = if (isSandstone) 0.46f else 0.68f

        // 4 heavy masonry stone piers
        for (offset in floatArrayOf(-halfSpan, -halfSpan * 0.38f, halfSpan * 0.38f, halfSpan)) {
            BakedTransformMatrix.setTransform(m, x + offset, y + deckH * 0.5f, z, prop.yawDeg, 2.4f, deckH, 3.8f * prop.scaleZ)
            out.addPart(armoredHullRaw, m, sr, sg, sb, 0f, 0f, 0f, 0.22f, 0.72f, 0.90f)
        }
        // Wide stone road deck & ornate parapet rails
        val fullSpan = halfSpan * 2.18f
        BakedTransformMatrix.setTransform(m, x, y + deckH, z, prop.yawDeg, fullSpan, 1.5f, 4.2f * prop.scaleZ)
        out.addPart(boxRaw, m, sr * 0.92f, sg * 0.92f, sb * 0.92f, 0f, 0f, 0f, 0.25f, 0.66f, 0.88f)
        BakedTransformMatrix.setTransform(m, x, y + deckH + 1.1f, z, prop.yawDeg, fullSpan * 0.98f, 0.55f, 4.35f * prop.scaleZ)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 1.6f, ng * 1.4f, nb * 0.8f, 0.2f, 0.2f, 0f)
    }

    /** Tokyo: Sleek elevated cyber-monorail viaduct with glowing maglev guide rails. */
    private fun bakeMonorailViaductStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val halfSpan = 13.5f * prop.scaleX
        val deckH = 11.2f * prop.scaleY
        val rad = Math.toRadians(prop.yawDeg.toDouble()).toFloat()
        val cosA = cos(rad)
        val sinA = sin(rad)
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)

        // Sleek cylindrical Y-piers
        for (side in floatArrayOf(-1f, 1f)) {
            val px = x + cosA * side * halfSpan
            val pz = z - sinA * side * halfSpan
            BakedTransformMatrix.setTransform(m, px, y + deckH * 0.5f, pz, 0f, 1.6f, deckH, 1.6f)
            out.addPart(cylRaw, m, 0.26f, 0.28f, 0.36f, 0f, 0f, 0f, 0.82f, 0.30f, 0.80f)
            BakedTransformMatrix.setTransform(m, px, y + deckH - 1.2f, pz, prop.yawDeg, 3.2f, 1.4f, 3.6f * prop.scaleZ)
            out.addPart(armoredHullRaw, m, 0.22f, 0.24f, 0.32f, nr * 0.15f, ng * 0.15f, nb * 0.15f, 0.84f, 0.28f, 0.80f)
        }
        // Maglev monorail beam + twin neon guide strips
        val fullSpan = halfSpan * 2.22f
        BakedTransformMatrix.setTransform(m, x, y + deckH, z, prop.yawDeg, fullSpan, 1.15f, 2.8f * prop.scaleZ)
        out.addPart(boxRaw, m, 0.22f, 0.24f, 0.32f, 0f, 0f, 0f, 0.86f, 0.24f, 0.85f)
        BakedTransformMatrix.setTransform(m, x, y + deckH + 0.68f, z, prop.yawDeg, fullSpan * 0.98f, 0.28f, 3.05f * prop.scaleZ)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.8f, ng * 2.4f, nb * 2.6f, 0.15f, 0.2f, 0f)
        BakedTransformMatrix.setTransform(m, x, y + deckH - 0.65f, z, prop.yawDeg, fullSpan * 0.96f, 0.24f, 2.95f * prop.scaleZ)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.2f, ng * 2.0f, nb * 2.2f, 0.15f, 0.2f, 0f)
    }

    /** New York — Empire Spire: stepped Art Deco limestone-and-steel skyscraper (summit beacon stays dynamic). */
    private fun bakeEmpireSpireStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, 0)
        val buildingSeed = buildingFacadeSeed(prop)

        // Wide Art Deco base podium
        val baseH = h * 0.18f
        BakedTransformMatrix.setTransform(m, x, y + baseH * 0.5f, z, prop.yawDeg, w * 1.16f, baseH, d * 1.12f)
        out.addPart(boxRaw, m, 0.42f, 0.46f, 0.54f, 0.04f, 0.08f, 0.12f, 0.62f, 0.42f, 0.84f)

        // Lower main shaft
        val tier1H = h * 0.38f
        BakedTransformMatrix.setTransform(m, x, y + baseH + tier1H * 0.5f, z, prop.yawDeg, w * 0.88f, tier1H, d * 0.86f)
        out.addPart(
            boxRaw,
            m,
            0.54f,
            0.58f,
            0.66f,
            nr * 0.05f,
            ng * 0.05f,
            nb * 0.06f,
            0.72f,
            0.12f,
            0f,
            facadeCols = maxOf(4f, w * 1.25f),
            facadeRows = maxOf(6f, tier1H * 0.90f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )

        // Mid Art Deco setback
        val tier2H = h * 0.20f
        val tier2Base = y + baseH + tier1H
        BakedTransformMatrix.setTransform(m, x, tier2Base + tier2H * 0.5f, z, prop.yawDeg, w * 0.62f, tier2H, d * 0.62f)
        out.addPart(
            boxRaw,
            m,
            0.62f,
            0.66f,
            0.74f,
            nr * 0.06f,
            ng * 0.06f,
            nb * 0.08f,
            0.78f,
            0.12f,
            0f,
            facadeCols = maxOf(3f, w * 0.90f),
            facadeRows = maxOf(4f, tier2H * 0.90f),
            facadeSeed = buildingSeed + 9.7f,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )

        // Illuminated crown lantern & observation deck band
        val crownH = h * 0.10f
        val crownBase = tier2Base + tier2H
        BakedTransformMatrix.setTransform(m, x, crownBase + crownH * 0.5f, z, prop.yawDeg, w * 0.38f, crownH, d * 0.38f)
        out.addPart(boxRaw, m, 0.78f, 0.84f, 0.92f, nr * 1.5f, ng * 1.5f, nb * 1.6f, 0.85f, 0.22f, 0.40f)

        // Twin glowing Art Deco setback trim rings
        BakedTransformMatrix.setTransform(m, x, tier2Base + 0.2f, z, prop.yawDeg, w * 0.92f, 0.42f, d * 0.90f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.4f, ng * 2.4f, nb * 2.4f, 0.2f, 0.2f, 0f)
        BakedTransformMatrix.setTransform(m, x, crownBase + crownH, z, prop.yawDeg, w * 0.42f, 0.38f, d * 0.42f)
        out.addPart(boxRaw, m, nr, ng, nb, nr * 2.8f, ng * 2.8f, nb * 2.8f, 0.2f, 0.2f, 0f)

        // Tapered Art Deco mooring mast + broadcast needle
        val needleBase = crownBase + crownH
        val needleH = h * 0.24f
        BakedTransformMatrix.setTransform(m, x, needleBase + needleH * 0.5f, z, 0f, 0.42f, needleH, 0.42f)
        out.addPart(coneRaw, m, 0.82f, 0.86f, 0.92f, nr * 0.6f, ng * 0.6f, nb * 0.8f, 0.90f, 0.20f, 0.25f)
    }

    /** London — Elizabeth Tower (Big Ben): Gothic sandstone clock tower (pulsing clock chamber & finial beacon stay dynamic). */
    private fun bakeBigBenTowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
        map: BattleMap,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val d = prop.scaleZ
        val (nr, ng, nb) = cityNeonColor(map, prop.accentVariant)
        val buildingSeed = buildingFacadeSeed(prop)

        // Reinforced Westminster stone plinth
        val plinthH = h * 0.12f
        BakedTransformMatrix.setTransform(m, x, y + plinthH * 0.5f, z, prop.yawDeg, w * 1.18f, plinthH, d * 1.18f)
        out.addPart(boxRaw, m, 0.46f, 0.42f, 0.36f, 0f, 0f, 0f, 0.25f, 0.72f, 0.90f)

        // Main Gothic sandstone clock shaft
        val shaftH = h * 0.52f
        val shaftBase = y + plinthH
        BakedTransformMatrix.setTransform(m, x, shaftBase + shaftH * 0.5f, z, prop.yawDeg, w * 0.86f, shaftH, d * 0.86f)
        out.addPart(
            boxRaw,
            m,
            0.68f,
            0.60f,
            0.46f,
            0.05f,
            0.04f,
            0.02f,
            0.30f,
            0.16f,
            0f,
            facadeCols = maxOf(3f, w * 1.05f),
            facadeRows = maxOf(5f, shaftH * 0.85f),
            facadeSeed = buildingSeed,
            facadeMode = 1f,
            facadeGlowR = nr,
            facadeGlowG = ng,
            facadeGlowB = nb,
        )

        // Belfry gallery collar (clock chamber between shaftBase + shaftH and belfryBase stays dynamic)
        val clockH = h * 0.14f
        val belfryBase = shaftBase + shaftH + clockH
        BakedTransformMatrix.setTransform(m, x, belfryBase + h * 0.03f, z, prop.yawDeg, w * 0.78f, h * 0.06f, d * 0.78f)
        out.addPart(boxRaw, m, 0.42f, 0.38f, 0.34f, 0.08f, 0.06f, 0.04f, 0.45f, 0.55f, 0.75f)

        // Steep Gothic slate spire roof
        val spireH = h * 0.24f
        BakedTransformMatrix.setTransform(
            m,
            x,
            belfryBase + h * 0.06f + spireH * 0.5f,
            z,
            prop.yawDeg + 45f,
            w * 0.72f,
            spireH,
            d * 0.72f,
        )
        out.addPart(coneRaw, m, 0.26f, 0.30f, 0.34f, 0.04f, 0.05f, 0.06f, 0.65f, 0.38f, 0.55f)
    }

    /** Tokyo — Tokyo Tower: vermilion-and-white splayed lattice tower (summit beacon stays dynamic). */
    private fun bakeTokyoTowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val halfFoot = w * 0.42f
        val deck1Y = y + h * 0.42f
        val deck2Y = y + h * 0.72f
        val pulse = 0.82f

        // Four angled vermilion steel legs converging toward the main observation deck
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                BakedTransformMatrix.setTransform(
                    m,
                    x + sx * halfFoot * 0.62f,
                    y + h * 0.22f,
                    z + sz * halfFoot * 0.62f,
                    prop.yawDeg,
                    w * 0.16f,
                    h * 0.48f,
                    w * 0.16f,
                    pitchDeg = -sz * 13f,
                    rollDeg = sx * 13f,
                )
                out.addPart(boxRaw, m, 0.94f, 0.26f, 0.14f, 0.42f * pulse, 0.10f * pulse, 0.04f, 0.76f, 0.34f, 0.45f)
            }
        }

        // Main observation deck (white & warm amber illuminated collar)
        BakedTransformMatrix.setTransform(m, x, deck1Y, z, prop.yawDeg, w * 0.58f, h * 0.08f, w * 0.58f)
        out.addPart(boxRaw, m, 0.96f, 0.94f, 0.90f, 1.35f * pulse, 0.78f * pulse, 0.28f * pulse, 0.55f, 0.28f, 0.35f)

        // Upper tapered vermilion/white lattice shaft
        val upperH = h * 0.30f
        BakedTransformMatrix.setTransform(m, x, deck1Y + upperH * 0.5f, z, prop.yawDeg, w * 0.28f, upperH, w * 0.28f)
        out.addPart(coneRaw, m, 0.96f, 0.30f, 0.16f, 0.48f * pulse, 0.14f * pulse, 0.06f, 0.80f, 0.32f, 0.40f)

        // Top observation deck
        BakedTransformMatrix.setTransform(m, x, deck2Y, z, prop.yawDeg, w * 0.30f, h * 0.06f, w * 0.30f)
        out.addPart(boxRaw, m, 0.98f, 0.96f, 0.92f, 1.5f * pulse, 0.92f * pulse, 0.34f * pulse, 0.55f, 0.25f, 0.30f)

        // Tall white-and-vermilion broadcast antenna spire
        val spireH = h * 0.28f
        BakedTransformMatrix.setTransform(m, x, deck2Y + spireH * 0.5f, z, 0f, 0.38f, spireH, 0.38f)
        out.addPart(cylRaw, m, 0.96f, 0.94f, 0.92f, 0.35f, 0.20f, 0.12f, 0.88f, 0.24f, 0.25f)
    }

    /** Paris — Eiffel Tower: 4-legged wrought-iron lattice arch base and tapered spire (summit beacon stays dynamic). */
    private fun bakeEiffelTowerStatic(
        out: StaticPbrMeshBuilder,
        m: FloatArray,
        prop: CanyonProp,
    ) {
        val x = prop.x
        val y = prop.y
        val z = prop.z
        val w = prop.scaleX
        val h = prop.scaleY
        val halfFoot = w * 0.46f
        val deck1Y = y + h * 0.26f
        val deck2Y = y + h * 0.52f
        val shimmer = 0.84f

        // Four sweeping splayed wrought-iron legs
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                BakedTransformMatrix.setTransform(
                    m,
                    x + sx * halfFoot * 0.66f,
                    y + h * 0.14f,
                    z + sz * halfFoot * 0.66f,
                    prop.yawDeg,
                    w * 0.17f,
                    h * 0.32f,
                    w * 0.17f,
                    pitchDeg = -sz * 18f,
                    rollDeg = sx * 18f,
                )
                out.addPart(boxRaw, m, 0.38f, 0.34f, 0.30f, 0.22f * shimmer, 0.16f * shimmer, 0.06f, 0.82f, 0.36f, 0.55f)
            }
        }

        // First-level viewing deck with champagne golden floodlights
        BakedTransformMatrix.setTransform(m, x, deck1Y, z, prop.yawDeg, w * 0.72f, h * 0.055f, w * 0.72f)
        out.addPart(boxRaw, m, 0.56f, 0.48f, 0.36f, 1.35f * shimmer, 0.98f * shimmer, 0.36f * shimmer, 0.72f, 0.30f, 0.45f)

        // Mid-section converging lattice legs
        val midH = h * 0.26f
        BakedTransformMatrix.setTransform(m, x, deck1Y + midH * 0.5f, z, prop.yawDeg, w * 0.48f, midH, w * 0.48f)
        out.addPart(coneRaw, m, 0.40f, 0.36f, 0.32f, 0.32f * shimmer, 0.24f * shimmer, 0.09f, 0.80f, 0.36f, 0.55f)

        // Second-level observation deck
        BakedTransformMatrix.setTransform(m, x, deck2Y, z, prop.yawDeg, w * 0.40f, h * 0.05f, w * 0.40f)
        out.addPart(boxRaw, m, 0.62f, 0.54f, 0.40f, 1.55f * shimmer, 1.15f * shimmer, 0.42f * shimmer, 0.72f, 0.28f, 0.40f)

        // Slender tapered upper tower + summit spire
        val upperH = h * 0.46f
        BakedTransformMatrix.setTransform(m, x, deck2Y + upperH * 0.5f, z, prop.yawDeg, w * 0.26f, upperH, w * 0.26f)
        out.addPart(coneRaw, m, 0.46f, 0.42f, 0.36f, 0.46f * shimmer, 0.34f * shimmer, 0.14f, 0.84f, 0.32f, 0.45f)
    }
}

object MeshBuilders {
    private fun uploadMesh(
        vertices: FloatArray,
        indices: IntArray,
    ): GlMesh {
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        val ibos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        GLES30.glGenBuffers(1, ibos, 0)

        GLES30.glBindVertexArray(vaos[0])

        val vBuf =
            ByteBuffer
                .allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(vertices)
        vBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        val iBuf =
            ByteBuffer
                .allocateDirect(indices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asIntBuffer()
                .put(indices)
        iBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibos[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4 // 3 pos + 3 normal + 2 uv
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindVertexArray(0)
        return GlMesh(vaos[0], vbos[0], ibos[0], indices.size)
    }

    internal fun uploadStaticPbrMesh(
        vertices: FloatArray,
        indices: IntArray,
    ): GlMesh {
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        val ibos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        GLES30.glGenBuffers(1, ibos, 0)

        GLES30.glBindVertexArray(vaos[0])

        val vBuf =
            ByteBuffer
                .allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(vertices)
        vBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        val iBuf =
            ByteBuffer
                .allocateDirect(indices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asIntBuffer()
                .put(indices)
        iBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibos[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        val stride = StaticPbrMeshBuilder.VERTEX_FLOATS * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, stride, 11 * 4)
        GLES30.glEnableVertexAttribArray(5)
        GLES30.glVertexAttribPointer(5, 3, GLES30.GL_FLOAT, false, stride, 14 * 4)
        GLES30.glEnableVertexAttribArray(6)
        GLES30.glVertexAttribPointer(6, 4, GLES30.GL_FLOAT, false, stride, 17 * 4)
        GLES30.glEnableVertexAttribArray(7)
        GLES30.glVertexAttribPointer(7, 3, GLES30.GL_FLOAT, false, stride, 21 * 4)

        GLES30.glBindVertexArray(0)
        return GlMesh(vaos[0], vbos[0], ibos[0], indices.size)
    }

    internal fun uploadStaticShadowMesh(
        vertices: FloatArray,
        indices: IntArray,
    ): GlMesh {
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        val ibos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        GLES30.glGenBuffers(1, ibos, 0)

        GLES30.glBindVertexArray(vaos[0])

        val vBuf =
            ByteBuffer
                .allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(vertices)
        vBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        val iBuf =
            ByteBuffer
                .allocateDirect(indices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asIntBuffer()
                .put(indices)
        iBuf.position(0)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibos[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        val stride = StaticShadowMeshBuilder.VERTEX_FLOATS * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 5 * 4)

        GLES30.glBindVertexArray(0)
        return GlMesh(vaos[0], vbos[0], ibos[0], indices.size)
    }

    private fun appendQuadStripIndices(
        indices: MutableList<Int>,
        segments: Int,
        baseVertex: Int = 0,
    ) {
        for (i in 0 until segments) {
            val b = baseVertex + i * 2
            indices.add(b)
            indices.add(b + 1)
            indices.add(b + 2)
            indices.add(b + 1)
            indices.add(b + 3)
            indices.add(b + 2)
        }
    }

    private fun appendGridIndices(
        indices: MutableList<Int>,
        rows: Int,
        cols: Int,
        baseVertex: Int = 0,
    ) {
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i0 = baseVertex + r * stride + c
                val i1 = i0 + 1
                val i2 = i0 + stride
                val i3 = i2 + 1
                indices.add(i0)
                indices.add(i2)
                indices.add(i1)
                indices.add(i1)
                indices.add(i2)
                indices.add(i3)
            }
        }
    }

    private fun appendTriangleFanIndices(
        indices: MutableList<Int>,
        centerVertex: Int,
        segments: Int,
        ringStartVertex: Int = centerVertex + 1,
    ) {
        for (i in 0 until segments) {
            indices.add(centerVertex)
            indices.add(ringStartVertex + i + 1)
            indices.add(ringStartVertex + i)
        }
    }

    private fun cappedFrustumData(
        segments: Int,
        topScale: Float,
        angleOffset: Double,
        sideNormalY: Float,
        uScale: Float,
    ): RawMeshData {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val ang = u * (2.0 * PI) + angleOffset
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            val nx: Float
            val ny: Float
            val nz: Float
            if (sideNormalY == 0f) {
                nx = c
                ny = 0f
                nz = s
            } else {
                val len = sqrt(c * c + sideNormalY * sideNormalY + s * s)
                nx = c / len
                ny = sideNormalY / len
                nz = s / len
            }
            verts.addAll(listOf(c * 0.5f, -0.5f, s * 0.5f, nx, ny, nz, u * uScale, 0f))
            verts.addAll(listOf(c * 0.5f * topScale, 0.5f, s * 0.5f * topScale, nx, ny, nz, u * uScale, 1f))
        }
        appendQuadStripIndices(indices, segments)
        val topCenter = verts.size / 8
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * (2.0 * PI) + angleOffset
            val x = cos(ang).toFloat() * 0.5f * topScale
            val z = sin(ang).toFloat() * 0.5f * topScale
            verts.addAll(listOf(x, 0.5f, z, 0f, 1f, 0f, x + 0.5f, z + 0.5f))
        }
        appendTriangleFanIndices(indices, topCenter, segments)
        return RawMeshData(verts.toFloatArray(), indices.toIntArray())
    }

    private inline fun sphericalGridData(
        rings: Int,
        sectors: Int,
        appendVertex: (verts: MutableList<Float>, x: Float, y: Float, z: Float, u: Float, v: Float) -> Unit,
    ): RawMeshData {
        val verts = ArrayList<Float>((rings + 1) * (sectors + 1) * 8)
        val indices = ArrayList<Int>(rings * sectors * 6)
        for (r in 0..rings) {
            val v = r.toFloat() / rings
            val phi = v * PI
            val y = cos(phi).toFloat()
            val sinPhi = sin(phi).toFloat()
            for (s in 0..sectors) {
                val u = s.toFloat() / sectors
                val theta = u * 2.0 * PI
                val x = (sinPhi * cos(theta)).toFloat()
                val z = (sinPhi * sin(theta)).toFloat()
                appendVertex(verts, x, y, z, u, v)
            }
        }
        appendGridIndices(indices, rings, sectors)
        return RawMeshData(verts.toFloatArray(), indices.toIntArray())
    }

    private inline fun createSphericalGrid(
        rings: Int,
        sectors: Int,
        appendVertex: (verts: MutableList<Float>, x: Float, y: Float, z: Float, u: Float, v: Float) -> Unit,
    ): GlMesh {
        val raw = sphericalGridData(rings, sectors, appendVertex)
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun createTerrainMesh(
        cols: Int = 64,
        rows: Int = 68,
    ): GlMesh {
        val stride = cols + 1
        val heights = FloatArray(stride * (rows + 1))
        val stepX = (TerrainHeightfield.MAX_X - TerrainHeightfield.MIN_X) / cols
        val stepZ = (TerrainHeightfield.MAX_Z - TerrainHeightfield.MIN_Z) / rows

        for (r in 0..rows) {
            val z = TerrainHeightfield.MIN_Z + r * stepZ
            val rowOff = r * stride
            for (c in 0..cols) {
                val x = TerrainHeightfield.MIN_X + c * stepX
                heights[rowOff + c] = TerrainHeightfield.getHeight(x, z)
            }
        }

        val verts = FloatArray(stride * (rows + 1) * 8)
        var vIdx = 0
        for (r in 0..rows) {
            val tz = r.toFloat() / rows
            val z = TerrainHeightfield.MIN_Z + r * stepZ
            val rPrev = (r - 1).coerceAtLeast(0)
            val rNext = (r + 1).coerceAtMost(rows)
            for (c in 0..cols) {
                val tx = c.toFloat() / cols
                val x = TerrainHeightfield.MIN_X + c * stepX
                val y = heights[r * stride + c]
                val cPrev = (c - 1).coerceAtLeast(0)
                val cNext = (c + 1).coerceAtMost(cols)

                val hL = heights[r * stride + cPrev]
                val hR = heights[r * stride + cNext]
                val hD = heights[rPrev * stride + c]
                val hU = heights[rNext * stride + c]

                val nx = (hL - hR) / ((cNext - cPrev).coerceAtLeast(1) * stepX)
                val ny = 1f
                val nz = (hD - hU) / ((rNext - rPrev).coerceAtLeast(1) * stepZ)
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)

                verts[vIdx++] = x
                verts[vIdx++] = y
                verts[vIdx++] = z
                verts[vIdx++] = nx * invLen
                verts[vIdx++] = ny * invLen
                verts[vIdx++] = nz * invLen
                verts[vIdx++] = tx * 8f
                verts[vIdx++] = tz * 8f
            }
        }
        val indices = ArrayList<Int>(cols * rows * 6)
        appendGridIndices(indices, rows, cols)
        return uploadMesh(verts, indices.toIntArray())
    }

    fun unitBoxData(): RawMeshData {
        val v =
            floatArrayOf(
                // Front (+Z)
                -0.5f,
                -0.5f,
                0.5f,
                0f,
                0f,
                1f,
                0f,
                0f,
                0.5f,
                -0.5f,
                0.5f,
                0f,
                0f,
                1f,
                1f,
                0f,
                0.5f,
                0.5f,
                0.5f,
                0f,
                0f,
                1f,
                1f,
                1f,
                -0.5f,
                0.5f,
                0.5f,
                0f,
                0f,
                1f,
                0f,
                1f,
                // Back (-Z)
                0.5f,
                -0.5f,
                -0.5f,
                0f,
                0f,
                -1f,
                0f,
                0f,
                -0.5f,
                -0.5f,
                -0.5f,
                0f,
                0f,
                -1f,
                1f,
                0f,
                -0.5f,
                0.5f,
                -0.5f,
                0f,
                0f,
                -1f,
                1f,
                1f,
                0.5f,
                0.5f,
                -0.5f,
                0f,
                0f,
                -1f,
                0f,
                1f,
                // Right (+X)
                0.5f,
                -0.5f,
                0.5f,
                1f,
                0f,
                0f,
                0f,
                0f,
                0.5f,
                -0.5f,
                -0.5f,
                1f,
                0f,
                0f,
                1f,
                0f,
                0.5f,
                0.5f,
                -0.5f,
                1f,
                0f,
                0f,
                1f,
                1f,
                0.5f,
                0.5f,
                0.5f,
                1f,
                0f,
                0f,
                0f,
                1f,
                // Left (-X)
                -0.5f,
                -0.5f,
                -0.5f,
                -1f,
                0f,
                0f,
                0f,
                0f,
                -0.5f,
                -0.5f,
                0.5f,
                -1f,
                0f,
                0f,
                1f,
                0f,
                -0.5f,
                0.5f,
                0.5f,
                -1f,
                0f,
                0f,
                1f,
                1f,
                -0.5f,
                0.5f,
                -0.5f,
                -1f,
                0f,
                0f,
                0f,
                1f,
                // Top (+Y)
                -0.5f,
                0.5f,
                0.5f,
                0f,
                1f,
                0f,
                0f,
                0f,
                0.5f,
                0.5f,
                0.5f,
                0f,
                1f,
                0f,
                1f,
                0f,
                0.5f,
                0.5f,
                -0.5f,
                0f,
                1f,
                0f,
                1f,
                1f,
                -0.5f,
                0.5f,
                -0.5f,
                0f,
                1f,
                0f,
                0f,
                1f,
                // Bottom (-Y)
                -0.5f,
                -0.5f,
                -0.5f,
                0f,
                -1f,
                0f,
                0f,
                0f,
                0.5f,
                -0.5f,
                -0.5f,
                0f,
                -1f,
                0f,
                1f,
                0f,
                0.5f,
                -0.5f,
                0.5f,
                0f,
                -1f,
                0f,
                1f,
                1f,
                -0.5f,
                -0.5f,
                0.5f,
                0f,
                -1f,
                0f,
                0f,
                1f,
            )
        val idx = IntArray(36)
        for (f in 0 until 6) {
            val base = f * 4
            val o = f * 6
            idx[o] = base
            idx[o + 1] = base + 1
            idx[o + 2] = base + 2
            idx[o + 3] = base
            idx[o + 4] = base + 2
            idx[o + 5] = base + 3
        }
        return RawMeshData(v, idx)
    }

    fun createUnitBox(): GlMesh {
        val raw = unitBoxData()
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun armoredHullData(
        segments: Int = 8,
        topScale: Float = 0.72f,
    ): RawMeshData =
        cappedFrustumData(
            segments = segments,
            topScale = topScale,
            angleOffset = PI / segments,
            sideNormalY = 0.28f,
            uScale = 2f,
        )

    /** Tapered armored hexagonal/octagonal chassis hull for realistic military vehicles & mechs. */
    fun createArmoredHull(
        segments: Int = 8,
        topScale: Float = 0.72f,
    ): GlMesh {
        val raw = armoredHullData(segments, topScale)
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun boulderData(): RawMeshData =
        sphericalGridData(rings = 8, sectors = 10) { verts, xBase, yBase, zBase, u, v ->
            val crag = 0.78f + 0.24f * sin(xBase * 5.2f + zBase * 3.7f) + 0.14f * cos(yBase * 6.4f - xBase * 4.1f)
            val px = xBase * crag
            val py = (yBase * 0.72f + 0.15f) * crag
            val pz = zBase * crag
            val len = sqrt(px * px + py * py + pz * pz).coerceAtLeast(0.01f)
            verts.addAll(listOf(px, py, pz, px / len, py / len, pz / len, u * 2f, v * 2f))
        }

    /** Sculpted craggy sandstone canyon boulder mesh. */
    fun createBoulderMesh(): GlMesh {
        val raw = boulderData()
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun cylinderData(segments: Int = 12): RawMeshData =
        cappedFrustumData(
            segments = segments,
            topScale = 1f,
            angleOffset = 0.0,
            sideNormalY = 0f,
            uScale = 1f,
        )

    fun createCylinder(segments: Int = 12): GlMesh {
        val raw = cylinderData(segments)
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun coneData(segments: Int = 12): RawMeshData {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val tipIdx = 0
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 1f))
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val ang = u * (2.0 * PI)
            val x = cos(ang).toFloat()
            val z = sin(ang).toFloat()
            val ny = 0.45f
            val len = sqrt(x * x + ny * ny + z * z)
            verts.addAll(listOf(x * 0.5f, -0.5f, z * 0.5f, x / len, ny / len, z / len, u, 0f))
        }
        appendTriangleFanIndices(indices, tipIdx, segments)
        return RawMeshData(verts.toFloatArray(), indices.toIntArray())
    }

    fun createCone(segments: Int = 12): GlMesh {
        val raw = coneData(segments)
        return uploadMesh(raw.vertices, raw.indices)
    }

    fun createSphere(
        rings: Int = 14,
        sectors: Int = 22,
    ): GlMesh =
        createSphericalGrid(rings = rings, sectors = sectors) { verts, x, y, z, u, v ->
            verts.addAll(listOf(x, y, z, x, y, z, u, v))
        }

    /**
     * Builds unit-radius regular icosahedron geometry (12 vertices, 20 outward-facing triangles).
     * Vertex layout matches [uploadMesh]: 8 floats per vertex (pos.xyz, normal.xyz, uv.xy).
     */
    internal fun buildIcosahedronGeometry(): MeshGeometry {
        val phi = ((1.0 + sqrt(5.0)) * 0.5).toFloat()
        val invLen = 1f / sqrt(1f + phi * phi)
        val a = invLen
        val b = phi * invLen

        val rawPositions =
            floatArrayOf(
                -a,
                b,
                0f,
                a,
                b,
                0f,
                -a,
                -b,
                0f,
                a,
                -b,
                0f,
                0f,
                -a,
                b,
                0f,
                a,
                b,
                0f,
                -a,
                -b,
                0f,
                a,
                -b,
                b,
                0f,
                -a,
                b,
                0f,
                a,
                -b,
                0f,
                -a,
                -b,
                0f,
                a,
            )

        val verts = FloatArray(12 * 8)
        for (i in 0 until 12) {
            val x = rawPositions[i * 3]
            val y = rawPositions[i * 3 + 1]
            val z = rawPositions[i * 3 + 2]
            val u = (atan2(z.toDouble(), x.toDouble()) / (2.0 * PI) + 0.5).toFloat()
            val v = (acos(y.coerceIn(-1f, 1f).toDouble()) / PI).toFloat()
            val o = i * 8
            verts[o] = x
            verts[o + 1] = y
            verts[o + 2] = z
            verts[o + 3] = x
            verts[o + 4] = y
            verts[o + 5] = z
            verts[o + 6] = u
            verts[o + 7] = v
        }

        val indices =
            intArrayOf(
                0,
                11,
                5,
                0,
                5,
                1,
                0,
                1,
                7,
                0,
                7,
                10,
                0,
                10,
                11,
                1,
                5,
                9,
                5,
                11,
                4,
                11,
                10,
                2,
                10,
                7,
                6,
                7,
                1,
                8,
                3,
                9,
                4,
                3,
                4,
                2,
                3,
                2,
                6,
                3,
                6,
                8,
                3,
                8,
                9,
                4,
                9,
                5,
                2,
                4,
                11,
                6,
                2,
                10,
                8,
                6,
                7,
                9,
                8,
                1,
            )
        return MeshGeometry(verts, indices)
    }

    /** Low-poly unit icosahedron (20 triangles) for instanced VFX particles and ambient dust. */
    fun createIcosahedron(): GlMesh {
        val geom = buildIcosahedronGeometry()
        return uploadMesh(geom.vertices, geom.indices)
    }

    fun createFlatRing(
        innerRatio: Float = 0.78f,
        segments: Int = 32,
    ): GlMesh {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val ang = u * 2.0 * PI
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            verts.addAll(listOf(c * innerRatio, 0f, s * innerRatio, 0f, 1f, 0f, u, 0f))
            verts.addAll(listOf(c, 0f, s, 0f, 1f, 0f, u, 1f))
        }
        appendQuadStripIndices(indices, segments)
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

    fun shadowDiscData(segments: Int = 20): RawMeshData {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        verts.addAll(listOf(0f, 0f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2.0 * PI
            val x = cos(ang).toFloat()
            val z = sin(ang).toFloat()
            verts.addAll(listOf(x, 0f, z, 0f, 1f, 0f, x * 0.5f + 0.5f, z * 0.5f + 0.5f))
        }
        appendTriangleFanIndices(indices, 0, segments)
        return RawMeshData(verts.toFloatArray(), indices.toIntArray())
    }

    /** Filled circular disc on XZ plane for realistic soft ground contact shadows. */
    fun createShadowDisc(segments: Int = 20): GlMesh {
        val raw = shadowDiscData(segments)
        return uploadMesh(raw.vertices, raw.indices)
    }
}
