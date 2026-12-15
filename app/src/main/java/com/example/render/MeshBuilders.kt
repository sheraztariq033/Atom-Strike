package com.example.render

import android.opengl.GLES30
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

class GlMesh(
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

    fun release() {
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(ibo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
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

    private fun createCappedFrustum(
        segments: Int,
        topScale: Float,
        angleOffset: Double,
        sideNormalY: Float,
        uScale: Float,
    ): GlMesh {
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
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

    private inline fun createSphericalGrid(
        rings: Int,
        sectors: Int,
        appendVertex: (verts: MutableList<Float>, x: Float, y: Float, z: Float, u: Float, v: Float) -> Unit,
    ): GlMesh {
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
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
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

    fun createUnitBox(): GlMesh {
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
        return uploadMesh(v, idx)
    }

    /** Tapered armored hexagonal/octagonal chassis hull for realistic military vehicles & mechs. */
    fun createArmoredHull(
        segments: Int = 8,
        topScale: Float = 0.72f,
    ): GlMesh =
        createCappedFrustum(
            segments = segments,
            topScale = topScale,
            angleOffset = PI / segments,
            sideNormalY = 0.28f,
            uScale = 2f,
        )

    /** Sculpted craggy sandstone canyon boulder mesh. */
    fun createBoulderMesh(): GlMesh =
        createSphericalGrid(rings = 8, sectors = 10) { verts, xBase, yBase, zBase, u, v ->
            val crag = 0.78f + 0.24f * sin(xBase * 5.2f + zBase * 3.7f) + 0.14f * cos(yBase * 6.4f - xBase * 4.1f)
            val px = xBase * crag
            val py = (yBase * 0.72f + 0.15f) * crag
            val pz = zBase * crag
            val len = sqrt(px * px + py * py + pz * pz).coerceAtLeast(0.01f)
            verts.addAll(listOf(px, py, pz, px / len, py / len, pz / len, u * 2f, v * 2f))
        }

    fun createCylinder(segments: Int = 12): GlMesh =
        createCappedFrustum(
            segments = segments,
            topScale = 1f,
            angleOffset = 0.0,
            sideNormalY = 0f,
            uScale = 1f,
        )

    fun createCone(segments: Int = 12): GlMesh {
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
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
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

    /** Filled circular disc on XZ plane for realistic soft ground contact shadows. */
    fun createShadowDisc(segments: Int = 20): GlMesh {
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
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }
}
