package com.vegspro.minicraft3d.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

open class Entity(
    var x: Float,
    var y: Float,
    var z: Float,
    var yaw: Float = 0f,
    var pitch: Float = 0f
) {
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var onGround = false
    open val height = 1.7f
    open val width = 0.4f
    open val eyeHeight = 1.55f

    fun lookDir(): FloatArray {
        val cp = cos(pitch)
        return floatArrayOf(
            sin(yaw) * cp,
            -sin(pitch),
            -cos(yaw) * cp
        )
    }
}

class Player(x: Float, y: Float, z: Float) : Entity(x, y, z) {
    var selectedBlock: BlockType = BlockType.DIRT
    var health = 20
    val inventory = mutableListOf(
        BlockType.DIRT, BlockType.STONE, BlockType.WOOD,
        BlockType.GRASS, BlockType.SAND
    )
    var invIndex = 0
}

class Mob(
    x: Float, y: Float, z: Float,
    val type: MobType = MobType.ZOMBIE
) : Entity(x, y, z) {
    override val height = 1.6f
    override val width = 0.35f
    var targetYaw = yaw
    var walkTimer = 0f
    var health = type.maxHealth

    enum class MobType(val maxHealth: Int, val color: FloatArray, val speed: Float) {
        ZOMBIE(10, floatArrayOf(0.2f, 0.55f, 0.2f, 1f), 1.4f),
        CREEPER(8, floatArrayOf(0.15f, 0.65f, 0.2f, 1f), 1.2f),
        PIG(6, floatArrayOf(0.9f, 0.55f, 0.55f, 1f), 1.6f)
    }

    fun updateAI(dt: Float, world: World, rng: Random) {
        walkTimer -= dt
        if (walkTimer <= 0f) {
            targetYaw = rng.nextFloat() * (Math.PI * 2).toFloat()
            walkTimer = 1.5f + rng.nextFloat() * 3f
        }
        yaw += (targetYaw - yaw) * 3f * dt
        val speed = type.speed
        vx = sin(yaw) * speed * 0.6f
        vz = -cos(yaw) * speed * 0.6f
    }
}

/** Simple AABB physics against solid blocks. */
fun Entity.applyPhysics(dt: Float, world: World) {
    // gravity
    vy -= 18f * dt
    if (vy < -25f) vy = -25f

    // move X
    x += vx * dt
    resolveAxis(world, 0)
    // move Z
    z += vz * dt
    resolveAxis(world, 2)
    // move Y
    y += vy * dt
    onGround = false
    resolveAxis(world, 1)

    // friction
    vx *= if (onGround) 0.7f else 0.95f
    vz *= if (onGround) 0.7f else 0.95f
}

private fun Entity.resolveAxis(world: World, axis: Int) {
    val halfW = width
    val minX = floorCoord(x - halfW)
    val maxX = floorCoord(x + halfW)
    val minY = floorCoord(y)
    val maxY = floorCoord(y + height)
    val minZ = floorCoord(z - halfW)
    val maxZ = floorCoord(z + halfW)

    for (bx in minX..maxX) {
        for (by in minY..maxY) {
            for (bz in minZ..maxZ) {
                if (!world.getBlock(bx, by, bz).solid) continue
                // AABB of block
                val bMinX = bx.toFloat()
                val bMaxX = bx + 1f
                val bMinY = by.toFloat()
                val bMaxY = by + 1f
                val bMinZ = bz.toFloat()
                val bMaxZ = bz + 1f

                val eMinX = x - halfW
                val eMaxX = x + halfW
                val eMinY = y
                val eMaxY = y + height
                val eMinZ = z - halfW
                val eMaxZ = z + halfW

                if (eMaxX <= bMinX || eMinX >= bMaxX ||
                    eMaxY <= bMinY || eMinY >= bMaxY ||
                    eMaxZ <= bMinZ || eMinZ >= bMaxZ) continue

                when (axis) {
                    0 -> { // X
                        if (vx > 0) x = bMinX - halfW
                        else x = bMaxX + halfW
                        vx = 0f
                    }
                    1 -> { // Y
                        if (vy > 0) {
                            y = bMinY - height
                            vy = 0f
                        } else {
                            y = bMaxY
                            vy = 0f
                            onGround = true
                        }
                    }
                    2 -> { // Z
                        if (vz > 0) z = bMinZ - halfW
                        else z = bMaxZ + halfW
                        vz = 0f
                    }
                }
            }
        }
    }
}

private fun floorCoord(v: Float): Int = kotlin.math.floor(v.toDouble()).toInt()
