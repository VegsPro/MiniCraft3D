package com.vegspro.minicraft3d.game

import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.cos
import kotlin.random.Random
import java.util.concurrent.ConcurrentHashMap

data class SeedInfo(val seed: Long, val name: String)

/**
 * Infinite chunked world. Chunks 16x64x16, generated from seed + chunk coords.
 */
class World(val seed: Long = 42L) {
    companion object {
        const val CHUNK_SIZE = 16
        const val CHUNK_HEIGHT = 64
        const val LOAD_RADIUS = 3 // chunks around player

        val PRESET_SEEDS = listOf(
            SeedInfo(42L, "Классика"),
            SeedInfo(12345L, "Холмы"),
            SeedInfo(777L, "Удача"),
            SeedInfo(2024L, "Год 2024"),
            SeedInfo(1337L, "Leet"),
            SeedInfo(99999L, "Плоскогорье"),
            SeedInfo(31415L, "Пи"),
            SeedInfo(0L, "Ноль")
        )
    }

    class Chunk(val cx: Int, val cz: Int) {
        val blocks = ByteArray(CHUNK_SIZE * CHUNK_HEIGHT * CHUNK_SIZE)
        @Volatile var meshDirty = true
        var meshVerts: FloatArray? = null
        var meshCount = 0
    }

    private val chunks = ConcurrentHashMap<Long, Chunk>()

    private fun key(cx: Int, cz: Int): Long =
        (cx.toLong() shl 32) xor (cz.toLong() and 0xffffffffL)

    fun chunkAt(cx: Int, cz: Int): Chunk {
        return chunks.getOrPut(key(cx, cz)) { generateChunk(cx, cz) }
    }

    fun ensureLoaded(playerX: Float, playerZ: Float) {
        val pcx = floor(playerX / CHUNK_SIZE).toInt()
        val pcz = floor(playerZ / CHUNK_SIZE).toInt()
        for (dx in -LOAD_RADIUS..LOAD_RADIUS) {
            for (dz in -LOAD_RADIUS..LOAD_RADIUS) {
                chunkAt(pcx + dx, pcz + dz)
            }
        }
        // unload far chunks
        val toRemove = mutableListOf<Long>()
        for ((k, c) in chunks) {
            if (kotlin.math.abs(c.cx - pcx) > LOAD_RADIUS + 1 ||
                kotlin.math.abs(c.cz - pcz) > LOAD_RADIUS + 1) {
                toRemove.add(k)
            }
        }
        toRemove.forEach { chunks.remove(it) }
    }

    fun loadedChunks(): Collection<Chunk> = chunks.values

    private fun worldToChunk(x: Int): Int = floor(x.toDouble() / CHUNK_SIZE).toInt().let {
        // handle negative properly
        if (x < 0 && x % CHUNK_SIZE != 0) it - 0 else floor(x.toDouble() / CHUNK_SIZE).toInt()
    }

    private fun localCoord(world: Int): Int {
        var l = world % CHUNK_SIZE
        if (l < 0) l += CHUNK_SIZE
        return l
    }

    fun getBlock(x: Int, y: Int, z: Int): BlockType {
        if (y < 0 || y >= CHUNK_HEIGHT) return if (y < 0) BlockType.BEDROCK else BlockType.AIR
        val cx = floorDiv(x, CHUNK_SIZE)
        val cz = floorDiv(z, CHUNK_SIZE)
        val chunk = chunks[key(cx, cz)] ?: return BlockType.AIR // not loaded = air for physics edge
        val lx = floorMod(x, CHUNK_SIZE)
        val lz = floorMod(z, CHUNK_SIZE)
        return BlockType.fromId(chunk.blocks[idx(lx, y, lz)])
    }

    fun setBlock(x: Int, y: Int, z: Int, type: BlockType) {
        if (y < 0 || y >= CHUNK_HEIGHT) return
        val cx = floorDiv(x, CHUNK_SIZE)
        val cz = floorDiv(z, CHUNK_SIZE)
        val chunk = chunkAt(cx, cz)
        val lx = floorMod(x, CHUNK_SIZE)
        val lz = floorMod(z, CHUNK_SIZE)
        chunk.blocks[idx(lx, y, lz)] = type.id
        chunk.meshDirty = true
        // neighbor chunk faces
        if (lx == 0) chunks[key(cx - 1, cz)]?.let { it.meshDirty = true }
        if (lx == CHUNK_SIZE - 1) chunks[key(cx + 1, cz)]?.let { it.meshDirty = true }
        if (lz == 0) chunks[key(cx, cz - 1)]?.let { it.meshDirty = true }
        if (lz == CHUNK_SIZE - 1) chunks[key(cx, cz + 1)]?.let { it.meshDirty = true }
    }

    private fun idx(lx: Int, y: Int, lz: Int) = (y * CHUNK_SIZE + lz) * CHUNK_SIZE + lx

    private fun floorDiv(a: Int, b: Int): Int {
        var q = a / b
        if ((a xor b) < 0 && q * b != a) q--
        return q
    }

    private fun floorMod(a: Int, b: Int): Int {
        val r = a % b
        return if (r < 0) r + b else r
    }

    private fun heightAt(wx: Int, wz: Int): Int {
        val s = seed.toDouble()
        val n1 = sin((wx + s % 1000) * 0.12) * 4 + sin((wz + s % 700) * 0.09) * 3
        val n2 = sin(wx * 0.05 + wz * 0.07 + s * 0.001) * 6
        val n3 = sin(wx * 0.02 + wz * 0.03) * 3
        return (22 + n1 + n2 + n3).toInt().coerceIn(8, CHUNK_HEIGHT - 10)
    }

    private fun generateChunk(cx: Int, cz: Int): Chunk {
        val chunk = Chunk(cx, cz)
        val rng = Random(seed xor (cx.toLong() * 341873128712L) xor (cz.toLong() * 132897987541L))
        val baseX = cx * CHUNK_SIZE
        val baseZ = cz * CHUNK_SIZE

        for (lx in 0 until CHUNK_SIZE) {
            for (lz in 0 until CHUNK_SIZE) {
                val wx = baseX + lx
                val wz = baseZ + lz
                val h = heightAt(wx, wz)
                for (y in 0 until CHUNK_HEIGHT) {
                    val type = when {
                        y == 0 -> BlockType.BEDROCK
                        y < h - 4 -> BlockType.STONE
                        y < h -> BlockType.DIRT
                        y == h -> if (h < 14) BlockType.SAND else BlockType.GRASS
                        y < 12 -> BlockType.WATER
                        else -> BlockType.AIR
                    }
                    chunk.blocks[idx(lx, y, lz)] = type.id
                }
                // trees
                if (h > 16 && rng.nextFloat() < 0.025f) {
                    val trunkH = 3 + rng.nextInt(3)
                    for (ty in 1..trunkH) {
                        val yy = h + ty
                        if (yy < CHUNK_HEIGHT) chunk.blocks[idx(lx, yy, lz)] = BlockType.WOOD.id
                    }
                    for (dx in -2..2) for (dz in -2..2) for (dy in 0..2) {
                        if (dx * dx + dz * dz + dy * dy < 6 && rng.nextFloat() < 0.75f) {
                            val tlx = lx + dx
                            val tly = h + trunkH + dy
                            val tlz = lz + dz
                            if (tlx in 0 until CHUNK_SIZE && tlz in 0 until CHUNK_SIZE &&
                                tly in 0 until CHUNK_HEIGHT &&
                                chunk.blocks[idx(tlx, tly, tlz)] == BlockType.AIR.id) {
                                chunk.blocks[idx(tlx, tly, tlz)] = BlockType.LEAVES.id
                            }
                        }
                    }
                }
            }
        }
        chunk.meshDirty = true
        return chunk
    }

    fun surfaceY(x: Int, z: Int): Int {
        // ensure chunk
        chunkAt(floorDiv(x, CHUNK_SIZE), floorDiv(z, CHUNK_SIZE))
        for (y in CHUNK_HEIGHT - 1 downTo 0) {
            if (getBlock(x, y, z).solid) return y + 1
        }
        return 24
    }

    data class RayHit(val x: Int, val y: Int, val z: Int, val face: Int, val dist: Float)

    fun raycast(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, maxDist: Float = 6f): RayHit? {
        var x = floor(ox).toInt()
        var y = floor(oy).toInt()
        var z = floor(oz).toInt()

        val stepX = if (dx > 0) 1 else -1
        val stepY = if (dy > 0) 1 else -1
        val stepZ = if (dz > 0) 1 else -1

        val tDeltaX = if (dx != 0f) kotlin.math.abs(1f / dx) else Float.MAX_VALUE
        val tDeltaY = if (dy != 0f) kotlin.math.abs(1f / dy) else Float.MAX_VALUE
        val tDeltaZ = if (dz != 0f) kotlin.math.abs(1f / dz) else Float.MAX_VALUE

        var tMaxX = if (dx > 0) (floor(ox) + 1 - ox) * tDeltaX else (ox - floor(ox)) * tDeltaX
        var tMaxY = if (dy > 0) (floor(oy) + 1 - oy) * tDeltaY else (oy - floor(oy)) * tDeltaY
        var tMaxZ = if (dz > 0) (floor(oz) + 1 - oz) * tDeltaZ else (oz - floor(oz)) * tDeltaZ
        if (dx == 0f) tMaxX = Float.MAX_VALUE
        if (dy == 0f) tMaxY = Float.MAX_VALUE
        if (dz == 0f) tMaxZ = Float.MAX_VALUE

        var face = 1
        var dist = 0f

        repeat(80) {
            if (getBlock(x, y, z).solid) return RayHit(x, y, z, face, dist)
            when {
                tMaxX < tMaxY && tMaxX < tMaxZ -> {
                    dist = tMaxX; tMaxX += tDeltaX; x += stepX
                    face = if (stepX > 0) 0 else 1
                }
                tMaxY < tMaxZ -> {
                    dist = tMaxY; tMaxY += tDeltaY; y += stepY
                    face = if (stepY > 0) 2 else 3
                }
                else -> {
                    dist = tMaxZ; tMaxZ += tDeltaZ; z += stepZ
                    face = if (stepZ > 0) 4 else 5
                }
            }
            if (dist > maxDist) return null
        }
        return null
    }
}
