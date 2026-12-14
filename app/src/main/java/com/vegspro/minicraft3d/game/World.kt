package com.vegspro.minicraft3d.game

import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Voxel world generated from a seed.
 */
class World(
    val sizeX: Int = 64,
    val sizeY: Int = 48,
    val sizeZ: Int = 64,
    val seed: Long = 42L
) {
    private val blocks = ByteArray(sizeX * sizeY * sizeZ)
    private val rng = Random(seed)

    init {
        generate()
    }

    private fun index(x: Int, y: Int, z: Int): Int =
        (y * sizeZ + z) * sizeX + x

    fun inBounds(x: Int, y: Int, z: Int): Boolean =
        x in 0 until sizeX && y in 0 until sizeY && z in 0 until sizeZ

    fun getBlock(x: Int, y: Int, z: Int): BlockType {
        if (!inBounds(x, y, z)) return BlockType.AIR
        return BlockType.fromId(blocks[index(x, y, z)])
    }

    fun setBlock(x: Int, y: Int, z: Int, type: BlockType) {
        if (!inBounds(x, y, z)) return
        blocks[index(x, y, z)] = type.id
    }

    private fun heightAt(x: Int, z: Int): Int {
        val n1 = sin((x + seed % 1000) * 0.12) * 4 + sin((z + seed % 700) * 0.09) * 3
        val n2 = sin(x * 0.05 + z * 0.07 + seed * 0.001) * 6
        return (18 + n1 + n2).toInt().coerceIn(8, sizeY - 8)
    }

    private fun generate() {
        for (x in 0 until sizeX) {
            for (z in 0 until sizeZ) {
                val h = heightAt(x, z)
                for (y in 0 until sizeY) {
                    val type = when {
                        y == 0 -> BlockType.BEDROCK
                        y < h - 3 -> BlockType.STONE
                        y < h -> BlockType.DIRT
                        y == h -> if (h < 12) BlockType.SAND else BlockType.GRASS
                        y < 10 -> BlockType.WATER
                        else -> BlockType.AIR
                    }
                    setBlock(x, y, z, type)
                }
                if (h > 14 && rng.nextFloat() < 0.03f) {
                    val trunkH = 3 + rng.nextInt(3)
                    for (ty in 1..trunkH) {
                        setBlock(x, h + ty, z, BlockType.WOOD)
                    }
                    for (dx in -2..2) for (dz in -2..2) for (dy in 0..2) {
                        if (dx * dx + dz * dz + dy * dy < 6 && rng.nextFloat() < 0.8f) {
                            val lx = x + dx
                            val ly = h + trunkH + dy
                            val lz = z + dz
                            if (getBlock(lx, ly, lz) == BlockType.AIR) {
                                setBlock(lx, ly, lz, BlockType.LEAVES)
                            }
                        }
                    }
                }
            }
        }
    }

    fun surfaceY(x: Int, z: Int): Int {
        for (y in sizeY - 1 downTo 0) {
            if (getBlock(x, y, z).solid) return y + 1
        }
        return 20
    }

    data class RayHit(val x: Int, val y: Int, val z: Int, val face: Int, val dist: Float)

    /** DDA raycast — accurate and fast. */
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

        repeat(64) {
            if (getBlock(x, y, z).solid) {
                return RayHit(x, y, z, face, dist)
            }
            when {
                tMaxX < tMaxY && tMaxX < tMaxZ -> {
                    dist = tMaxX
                    tMaxX += tDeltaX
                    x += stepX
                    face = if (stepX > 0) 0 else 1
                }
                tMaxY < tMaxZ -> {
                    dist = tMaxY
                    tMaxY += tDeltaY
                    y += stepY
                    face = if (stepY > 0) 2 else 3
                }
                else -> {
                    dist = tMaxZ
                    tMaxZ += tDeltaZ
                    z += stepZ
                    face = if (stepZ > 0) 4 else 5
                }
            }
            if (dist > maxDist) return null
        }
        return null
    }

    companion object {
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
}

data class SeedInfo(val seed: Long, val name: String)
