package com.vegspro.minicraft3d.game

import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Simple flat + heightmap voxel world.
 * Chunk size 16x64x16, world size limited for mobile performance.
 */
class World(
    val sizeX: Int = 64,
    val sizeY: Int = 48,
    val sizeZ: Int = 64,
    seed: Long = System.currentTimeMillis()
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
        val n1 = sin(x * 0.12) * 4 + sin(z * 0.09) * 3
        val n2 = sin(x * 0.05 + z * 0.07) * 6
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
                // simple trees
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

    /** Raycast for block selection. Returns hit block + face normal. */
    data class RayHit(val x: Int, val y: Int, val z: Int, val face: Int)

    fun raycast(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, maxDist: Float = 6f): RayHit? {
        var t = 0f
        val step = 0.05f
        while (t < maxDist) {
            val px = ox + dx * t
            val py = oy + dy * t
            val pz = oz + dz * t
            val bx = floor(px).toInt()
            val by = floor(py).toInt()
            val bz = floor(pz).toInt()
            if (getBlock(bx, by, bz).solid) {
                // approximate face from previous free position
                val prevX = floor(ox + dx * (t - step)).toInt()
                val prevY = floor(oy + dy * (t - step)).toInt()
                val prevZ = floor(oz + dz * (t - step)).toInt()
                val face = when {
                    prevX != bx -> if (prevX < bx) 0 else 1 // -X / +X
                    prevY != by -> if (prevY < by) 2 else 3 // -Y / +Y
                    else -> if (prevZ < bz) 4 else 5       // -Z / +Z
                }
                return RayHit(bx, by, bz, face)
            }
            t += step
        }
        return null
    }
}
