package com.example.render

import android.opengl.GLES30
import com.example.game.TerrainHeightfield
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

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
        val indices = IntArray(cols * rows * 6)
        var iIdx = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i0 = r * stride + c
                val i1 = i0 + 1
                val i2 = i0 + stride
                val i3 = i2 + 1
                indices[iIdx++] = i0
                indices[iIdx++] = i2
                indices[iIdx++] = i1
                indices[iIdx++] = i1
                indices[iIdx++] = i2
                indices[iIdx++] = i3
            }
        }
        return uploadMesh(verts, indices)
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
    ): GlMesh {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val ang = u * (2.0 * PI) + PI / segments
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            val ny = 0.28f
            val len = sqrt(c * c + ny * ny + s * s)
            verts.addAll(listOf(c * 0.5f, -0.5f, s * 0.5f, c / len, ny / len, s / len, u * 2f, 0f))
            verts.addAll(listOf(c * 0.5f * topScale, 0.5f, s * 0.5f * topScale, c / len, ny / len, s / len, u * 2f, 1f))
        }
        for (i in 0 until segments) {
            val b = i * 2
            indices.addAll(listOf(b, b + 1, b + 2, b + 1, b + 3, b + 2))
        }
        val topCenter = verts.size / 8
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * (2.0 * PI) + PI / segments
            val x = cos(ang).toFloat() * 0.5f * topScale
            val z = sin(ang).toFloat() * 0.5f * topScale
            verts.addAll(listOf(x, 0.5f, z, 0f, 1f, 0f, x + 0.5f, z + 0.5f))
        }
        for (i in 0 until segments) {
            indices.addAll(listOf(topCenter, topCenter + 1 + i + 1, topCenter + 1 + i))
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

    /** Sculpted craggy sandstone canyon boulder mesh. */
    fun createBoulderMesh(): GlMesh {
        val rings = 8
        val sectors = 10
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for (r in 0..rings) {
            val v = r.toFloat() / rings
            val phi = v * PI
            val yBase = cos(phi).toFloat()
            val sinPhi = sin(phi).toFloat()
            for (s in 0..sectors) {
                val u = s.toFloat() / sectors
                val theta = u * 2.0 * PI
                val xBase = (sinPhi * cos(theta)).toFloat()
                val zBase = (sinPhi * sin(theta)).toFloat()
                val crag = 0.78f + 0.24f * sin(xBase * 5.2f + zBase * 3.7f) + 0.14f * cos(yBase * 6.4f - xBase * 4.1f)
                val px = xBase * crag
                val py = (yBase * 0.72f + 0.15f) * crag
                val pz = zBase * crag
                val len = sqrt(px * px + py * py + pz * pz).coerceAtLeast(0.01f)
                verts.addAll(listOf(px, py, pz, px / len, py / len, pz / len, u * 2f, v * 2f))
            }
        }
        val stride = sectors + 1
        for (r in 0 until rings) {
            for (s in 0 until sectors) {
                val i0 = r * stride + s
                val i1 = i0 + 1
                val i2 = i0 + stride
                val i3 = i2 + 1
                indices.addAll(listOf(i0, i2, i1, i1, i2, i3))
            }
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

    fun createCylinder(segments: Int = 12): GlMesh {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val ang = u * (2.0 * PI)
            val x = cos(ang).toFloat()
            val z = sin(ang).toFloat()
            verts.addAll(listOf(x * 0.5f, -0.5f, z * 0.5f, x, 0f, z, u, 0f))
            verts.addAll(listOf(x * 0.5f, 0.5f, z * 0.5f, x, 0f, z, u, 1f))
        }
        for (i in 0 until segments) {
            val b = i * 2
            indices.addAll(listOf(b, b + 1, b + 2, b + 1, b + 3, b + 2))
        }
        val topCenter = verts.size / 8
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * (2.0 * PI)
            val x = cos(ang).toFloat() * 0.5f
            val z = sin(ang).toFloat() * 0.5f
            verts.addAll(listOf(x, 0.5f, z, 0f, 1f, 0f, x + 0.5f, z + 0.5f))
        }
        for (i in 0 until segments) {
            indices.addAll(listOf(topCenter, topCenter + 1 + i + 1, topCenter + 1 + i))
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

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
        for (i in 0 until segments) {
            indices.addAll(listOf(tipIdx, 1 + i + 1, 1 + i))
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }

    fun createSphere(
        rings: Int = 14,
        sectors: Int = 22,
    ): GlMesh {
        val verts = ArrayList<Float>()
        val indices = ArrayList<Int>()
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
                verts.addAll(listOf(x, y, z, x, y, z, u, v))
            }
        }
        val stride = sectors + 1
        for (r in 0 until rings) {
            for (s in 0 until sectors) {
                val i0 = r * stride + s
                val i1 = i0 + 1
                val i2 = i0 + stride
                val i3 = i2 + 1
                indices.addAll(listOf(i0, i2, i1, i1, i2, i3))
            }
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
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
        for (i in 0 until segments) {
            val b = i * 2
            indices.addAll(listOf(b, b + 1, b + 2, b + 1, b + 3, b + 2))
        }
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
        for (i in 0 until segments) {
            indices.addAll(listOf(0, 1 + i + 1, 1 + i))
        }
        return uploadMesh(verts.toFloatArray(), indices.toIntArray())
    }
}
