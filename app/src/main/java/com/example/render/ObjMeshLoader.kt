package com.example.render

import android.content.res.AssetManager
import android.util.Log
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.sqrt

/**
 * Identifiers for bundled 3D Wavefront OBJ models located in `app/src/main/assets/models/`.
 */
enum class ModelAssetId(
    val assetPath: String,
) {
    ENEMY_ARACHNID("models/enemy_arachnid.obj"),
    ENEMY_IRONCLAD("models/enemy_ironclad.obj"),
    ENEMY_VIPER("models/enemy_viper.obj"),
    ENEMY_MORTAR("models/enemy_mortar.obj"),
    ENEMY_COLOSSUS("models/enemy_colossus.obj"),
    ENEMY_CYBORG_MECH("models/enemy_cyborg_mech.obj"),
    ENEMY_HOVER_DRONE("models/enemy_hover_drone.obj"),
    ENEMY_SERPENT_SEGMENT("models/enemy_serpent_segment.obj"),
    ENEMY_SKY_CARRIER("models/enemy_sky_carrier.obj"),
    ENEMY_SIEGE_WALKER("models/enemy_siege_walker.obj"),
    ENEMY_MUTANT_HOUND("models/enemy_mutant_hound.obj"),
    ENEMY_JUGGERNAUT_DRILL("models/enemy_juggernaut_drill.obj"),
    ENEMY_TESLA_RIG("models/enemy_tesla_rig.obj"),
    ENEMY_GRAVITY_ARCHITECT("models/enemy_gravity_architect.obj"),
    ENEMY_SWARM_HIVE("models/enemy_swarm_hive.obj"),
    STRONGHOLD_BASTION("models/stronghold_bastion.obj"),
    STRONGHOLD_TURRET("models/stronghold_turret.obj"),
    STRONGHOLD_BIODOME("models/stronghold_biodome.obj"),
    MISSILE_WARHEAD("models/missile_warhead.obj"),
    DEBRIS_FRAGMENT("models/debris_fragment.obj"),
}

/**
 * Pure-Kotlin Wavefront `.obj` mesh loader producing interleaved 8-float vertex buffers
 * (`pos3, normal3, uv2`) + 32-bit triangle index buffers (`RawMeshData`) ready for
 * OpenGL ES 3.0 VAO/VBO upload via [MeshBuilders.uploadRawMesh].
 *
 * Supports `v`, `vt`, `vn`, and `f` (`v/vt/vn`, `v//vn`, `v/vt`, `v`), negative relative
 * OBJ indices, polygon fan triangulation for quads/n-gons, and automatic smooth vertex
 * normal computation when `vn` records are omitted.
 */
object ObjMeshLoader {
    private const val TAG = "ObjMeshLoader"
    private const val FLOATS_PER_VERTEX = 8

    fun loadFromAssets(
        assets: AssetManager,
        assetPath: String,
    ): RawMeshData? =
        runCatching {
            assets.open(assetPath).use { stream -> parseStream(stream) }
        }.onFailure { err ->
            Log.w(TAG, "Failed to load OBJ asset $assetPath: ${err.message}")
        }.getOrNull()

    fun parseStream(inputStream: InputStream): RawMeshData = parseReader(BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)))

    fun parseText(objText: String): RawMeshData = parseReader(BufferedReader(objText.reader()))

    private fun parseReader(reader: BufferedReader): RawMeshData {
        val positions = ArrayList<Float>(1024)
        val texCoords = ArrayList<Float>(1024)
        val normals = ArrayList<Float>(1024)

        val outVerts = ArrayList<Float>(2048)
        val outIndices = ArrayList<Int>(2048)
        val dedupMap = HashMap<Long, Int>(1024)
        var anyMissingNormal = false

        reader.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line[0] == '#') return@forEachLine

            when {
                line.startsWith("v ") -> {
                    val parts = splitWhitespace(line, 1)
                    if (parts.size >= 3) {
                        positions.add(parts[0].toFloatOrNull() ?: 0f)
                        positions.add(parts[1].toFloatOrNull() ?: 0f)
                        positions.add(parts[2].toFloatOrNull() ?: 0f)
                    }
                }

                line.startsWith("vt ") -> {
                    val parts = splitWhitespace(line, 2)
                    if (parts.size >= 2) {
                        texCoords.add(parts[0].toFloatOrNull() ?: 0f)
                        texCoords.add(parts[1].toFloatOrNull() ?: 0f)
                    }
                }

                line.startsWith("vn ") -> {
                    val parts = splitWhitespace(line, 2)
                    if (parts.size >= 3) {
                        normals.add(parts[0].toFloatOrNull() ?: 0f)
                        normals.add(parts[1].toFloatOrNull() ?: 0f)
                        normals.add(parts[2].toFloatOrNull() ?: 0f)
                    }
                }

                line.startsWith("f ") -> {
                    val tokens = splitWhitespace(line, 1)
                    if (tokens.size >= 3) {
                        val posCount = positions.size / 3
                        val uvCount = texCoords.size / 2
                        val nrmCount = normals.size / 3
                        val faceVerts = IntArray(tokens.size)
                        for (i in tokens.indices) {
                            val (vIdx, vtIdx, vnIdx) = parseFaceToken(tokens[i], posCount, uvCount, nrmCount)
                            if (vnIdx < 0) anyMissingNormal = true
                            val key = packVertexKey(vIdx, vtIdx, vnIdx)
                            val existing = dedupMap[key]
                            if (existing != null) {
                                faceVerts[i] = existing
                            } else {
                                val newIndex = outVerts.size / FLOATS_PER_VERTEX
                                dedupMap[key] = newIndex
                                val pBase = vIdx * 3
                                outVerts.add(if (pBase in 0 until positions.size - 2) positions[pBase] else 0f)
                                outVerts.add(if (pBase in 0 until positions.size - 2) positions[pBase + 1] else 0f)
                                outVerts.add(if (pBase in 0 until positions.size - 2) positions[pBase + 2] else 0f)

                                val nBase = vnIdx * 3
                                if (vnIdx >= 0 && nBase in 0 until normals.size - 2) {
                                    outVerts.add(normals[nBase])
                                    outVerts.add(normals[nBase + 1])
                                    outVerts.add(normals[nBase + 2])
                                } else {
                                    outVerts.add(0f)
                                    outVerts.add(0f)
                                    outVerts.add(0f)
                                }

                                val tBase = vtIdx * 2
                                if (vtIdx >= 0 && tBase in 0 until texCoords.size - 1) {
                                    outVerts.add(texCoords[tBase])
                                    outVerts.add(texCoords[tBase + 1])
                                } else {
                                    outVerts.add(0f)
                                    outVerts.add(0f)
                                }
                                faceVerts[i] = newIndex
                            }
                        }
                        // Fan triangulation for triangles, quads, and convex n-gons
                        for (i in 1 until faceVerts.size - 1) {
                            outIndices.add(faceVerts[0])
                            outIndices.add(faceVerts[i])
                            outIndices.add(faceVerts[i + 1])
                        }
                    }
                }
            }
        }

        val vertsArray = FloatArray(outVerts.size) { outVerts[it] }
        val indicesArray = IntArray(outIndices.size) { outIndices[it] }

        if (anyMissingNormal && indicesArray.size >= 3) {
            recomputeSmoothNormals(vertsArray, indicesArray)
        } else {
            normalizeVertexNormals(vertsArray)
        }

        return RawMeshData(vertsArray, indicesArray)
    }

    private fun splitWhitespace(
        line: String,
        startOffset: Int,
    ): List<String> {
        val result = ArrayList<String>(4)
        var i = startOffset
        val n = line.length
        while (i < n) {
            while (i < n && line[i] <= ' ') i++
            val start = i
            while (i < n && line[i] > ' ') i++
            if (i > start) {
                result.add(line.substring(start, i))
            }
        }
        return result
    }

    private fun parseFaceToken(
        token: String,
        posCount: Int,
        uvCount: Int,
        nrmCount: Int,
    ): Triple<Int, Int, Int> {
        val firstSlash = token.indexOf('/')
        if (firstSlash < 0) {
            return Triple(resolveObjIndex(token.toIntOrNull() ?: 1, posCount), -1, -1)
        }
        val secondSlash = token.indexOf('/', firstSlash + 1)
        val vRaw = token.substring(0, firstSlash).toIntOrNull() ?: 1
        val vIdx = resolveObjIndex(vRaw, posCount)

        if (secondSlash < 0) {
            val vtRaw = token.substring(firstSlash + 1).toIntOrNull()
            val vtIdx = if (vtRaw != null) resolveObjIndex(vtRaw, uvCount) else -1
            return Triple(vIdx, vtIdx, -1)
        }

        val vtStr = token.substring(firstSlash + 1, secondSlash)
        val vnStr = token.substring(secondSlash + 1)
        val vtIdx = vtStr.toIntOrNull()?.let { resolveObjIndex(it, uvCount) } ?: -1
        val vnIdx = vnStr.toIntOrNull()?.let { resolveObjIndex(it, nrmCount) } ?: -1
        return Triple(vIdx, vtIdx, vnIdx)
    }

    private fun resolveObjIndex(
        raw: Int,
        count: Int,
    ): Int =
        when {
            raw > 0 -> (raw - 1).coerceIn(0, (count - 1).coerceAtLeast(0))
            raw < 0 -> (count + raw).coerceIn(0, (count - 1).coerceAtLeast(0))
            else -> 0
        }

    private fun packVertexKey(
        vIdx: Int,
        vtIdx: Int,
        vnIdx: Int,
    ): Long {
        val a = (vIdx.toLong() and 0xFFFFFL) shl 42
        val b = ((vtIdx + 1).toLong() and 0xFFFFFL) shl 21
        val c = ((vnIdx + 1).toLong() and 0x1FFFFFL)
        return a or b or c
    }

    private fun recomputeSmoothNormals(
        verts: FloatArray,
        indices: IntArray,
    ) {
        val vertCount = verts.size / FLOATS_PER_VERTEX
        for (i in 0 until vertCount) {
            val base = i * FLOATS_PER_VERTEX
            verts[base + 3] = 0f
            verts[base + 4] = 0f
            verts[base + 5] = 0f
        }
        var t = 0
        while (t + 2 < indices.size) {
            val i0 = indices[t] * FLOATS_PER_VERTEX
            val i1 = indices[t + 1] * FLOATS_PER_VERTEX
            val i2 = indices[t + 2] * FLOATS_PER_VERTEX
            val e1x = verts[i1] - verts[i0]
            val e1y = verts[i1 + 1] - verts[i0 + 1]
            val e1z = verts[i1 + 2] - verts[i0 + 2]
            val e2x = verts[i2] - verts[i0]
            val e2y = verts[i2 + 1] - verts[i0 + 1]
            val e2z = verts[i2 + 2] - verts[i0 + 2]
            val nx = e1y * e2z - e1z * e2y
            val ny = e1z * e2x - e1x * e2z
            val nz = e1x * e2y - e1y * e2x
            verts[i0 + 3] += nx
            verts[i0 + 4] += ny
            verts[i0 + 5] += nz
            verts[i1 + 3] += nx
            verts[i1 + 4] += ny
            verts[i1 + 5] += nz
            verts[i2 + 3] += nx
            verts[i2 + 4] += ny
            verts[i2 + 5] += nz
            t += 3
        }
        normalizeVertexNormals(verts)
    }

    private fun normalizeVertexNormals(verts: FloatArray) {
        val vertCount = verts.size / FLOATS_PER_VERTEX
        for (i in 0 until vertCount) {
            val base = i * FLOATS_PER_VERTEX
            val nx = verts[base + 3]
            val ny = verts[base + 4]
            val nz = verts[base + 5]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                verts[base + 3] = nx / len
                verts[base + 4] = ny / len
                verts[base + 5] = nz / len
            } else {
                verts[base + 3] = 0f
                verts[base + 4] = 1f
                verts[base + 5] = 0f
            }
        }
    }
}
