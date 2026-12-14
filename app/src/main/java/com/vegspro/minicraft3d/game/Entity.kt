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
        return floatArrayOf(sin(yaw) * cp, -sin(pitch), -cos(yaw) * cp)
    }

    fun distanceTo(ox: Float, oy: Float, oz: Float): Float {
        val dx = x - ox; val dy = y + height / 2f - oy; val dz = z - oz
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

class Player(x: Float, y: Float, z: Float) : Entity(x, y, z) {
    var health = 20
    val inventory = mutableListOf(
        BlockType.DIRT, BlockType.STONE, BlockType.WOOD,
        BlockType.GRASS, BlockType.SAND
    )
    var invIndex = 0
    var attackCooldown = 0f
}

/**
 * Simplified Minecraft-style voxel mobs matching the reference art.
 * Each type has multi-box body parts for renderer.
 */
class Mob(
    x: Float, y: Float, z: Float,
    val type: MobType
) : Entity(x, y, z) {
    override val height: Float get() = type.height
    override val width: Float get() = type.width
    var targetYaw = yaw
    var walkTimer = 0f
    var health = type.maxHealth
    var hurtFlash = 0f
    var dead = false
    var animPhase = 0f

    enum class MobType(
        val maxHealth: Int,
        val height: Float,
        val width: Float,
        val speed: Float,
        val hostile: Boolean,
        val label: String
    ) {
        ZOMBIE(20, 1.9f, 0.35f, 1.3f, true, "Зомби"),
        SKELETON(16, 1.9f, 0.3f, 1.4f, true, "Скелет"),
        CREEPER(16, 1.7f, 0.3f, 1.2f, true, "Крипер"),
        SPIDER(14, 0.9f, 0.55f, 1.6f, true, "Паук"),
        ENDERMAN(30, 2.8f, 0.3f, 1.5f, true, "Эндермен"),
        COW(10, 1.3f, 0.45f, 1.1f, false, "Корова"),
        SHEEP(8, 1.2f, 0.4f, 1.15f, false, "Овца"),
        PIG(8, 0.95f, 0.4f, 1.3f, false, "Свинья"),
        CHICKEN(4, 0.7f, 0.25f, 1.5f, false, "Курица"),
        WOLF(12, 0.85f, 0.35f, 1.7f, false, "Волк")
    }

    fun hurt(damage: Int, knockX: Float, knockZ: Float) {
        if (dead) return
        health -= damage
        hurtFlash = 0.35f
        vx += knockX * 5f
        vz += knockZ * 5f
        vy += 2.5f
        if (health <= 0) {
            dead = true
            health = 0
        }
    }

    fun updateAI(dt: Float, world: World, rng: Random, player: Player?) {
        if (dead) return
        if (hurtFlash > 0f) hurtFlash -= dt
        animPhase += dt * 6f

        walkTimer -= dt
        if (walkTimer <= 0f) {
            // hostile: sometimes chase player
            if (type.hostile && player != null && distanceTo(player.x, player.y, player.z) < 14f) {
                val dx = player.x - x
                val dz = player.z - z
                targetYaw = kotlin.math.atan2(dx, -dz)
                walkTimer = 0.4f + rng.nextFloat() * 0.6f
            } else {
                targetYaw = rng.nextFloat() * (Math.PI * 2).toFloat()
                walkTimer = 1.5f + rng.nextFloat() * 3f
            }
        }
        yaw += (targetYaw - yaw) * 4f * dt
        // normalize angle diff roughly
        val speed = type.speed
        vx = sin(yaw) * speed * 0.55f
        vz = -cos(yaw) * speed * 0.55f
    }

    /**
     * Body parts relative to feet position: (ox, oy, oz, w, h, d, r, g, b)
     * Coordinates in model space, facing -Z.
     */
    fun bodyParts(): List<FloatArray> {
        val flash = hurtFlash > 0f
        fun c(r: Float, g: Float, b: Float) =
            if (flash) floatArrayOf(1f, 0.25f, 0.25f) else floatArrayOf(r, g, b)

        return when (type) {
            MobType.ZOMBIE -> listOf(
                // head
                floatArrayOf(0f, 1.4f, 0f, 0.5f, 0.5f, 0.5f, *c(0.35f, 0.65f, 0.3f)),
                // body blue shirt
                floatArrayOf(0f, 0.85f, 0f, 0.45f, 0.55f, 0.28f, *c(0.25f, 0.4f, 0.75f)),
                // pants
                floatArrayOf(0f, 0.35f, 0f, 0.42f, 0.4f, 0.26f, *c(0.2f, 0.3f, 0.7f)),
                // arms
                floatArrayOf(-0.35f, 1.0f, 0.15f, 0.18f, 0.55f, 0.18f, *c(0.35f, 0.65f, 0.3f)),
                floatArrayOf(0.35f, 1.0f, 0.15f, 0.18f, 0.55f, 0.18f, *c(0.35f, 0.65f, 0.3f)),
                // legs
                floatArrayOf(-0.12f, 0f, 0f, 0.16f, 0.35f, 0.16f, *c(0.2f, 0.25f, 0.55f)),
                floatArrayOf(0.12f, 0f, 0f, 0.16f, 0.35f, 0.16f, *c(0.2f, 0.25f, 0.55f))
            )
            MobType.SKELETON -> listOf(
                floatArrayOf(0f, 1.45f, 0f, 0.45f, 0.45f, 0.45f, *c(0.92f, 0.92f, 0.9f)),
                floatArrayOf(0f, 0.9f, 0f, 0.35f, 0.55f, 0.22f, *c(0.88f, 0.88f, 0.85f)),
                floatArrayOf(-0.28f, 1.05f, 0f, 0.12f, 0.55f, 0.12f, *c(0.9f, 0.9f, 0.88f)),
                floatArrayOf(0.28f, 1.05f, 0f, 0.12f, 0.55f, 0.12f, *c(0.9f, 0.9f, 0.88f)),
                // bow
                floatArrayOf(0.35f, 1.0f, 0.1f, 0.08f, 0.5f, 0.08f, *c(0.55f, 0.35f, 0.15f)),
                floatArrayOf(-0.1f, 0f, 0f, 0.12f, 0.45f, 0.12f, *c(0.88f, 0.88f, 0.85f)),
                floatArrayOf(0.1f, 0f, 0f, 0.12f, 0.45f, 0.12f, *c(0.88f, 0.88f, 0.85f))
            )
            MobType.CREEPER -> listOf(
                floatArrayOf(0f, 1.25f, 0f, 0.45f, 0.45f, 0.45f, *c(0.35f, 0.75f, 0.3f)),
                floatArrayOf(0f, 0.7f, 0f, 0.4f, 0.55f, 0.28f, *c(0.3f, 0.7f, 0.28f)),
                floatArrayOf(-0.12f, 0f, 0f, 0.16f, 0.4f, 0.16f, *c(0.28f, 0.65f, 0.25f)),
                floatArrayOf(0.12f, 0f, 0f, 0.16f, 0.4f, 0.16f, *c(0.28f, 0.65f, 0.25f))
            )
            MobType.SPIDER -> listOf(
                // body
                floatArrayOf(0f, 0.35f, 0f, 0.55f, 0.35f, 0.7f, *c(0.15f, 0.12f, 0.12f)),
                // head
                floatArrayOf(0f, 0.35f, -0.45f, 0.4f, 0.3f, 0.35f, *c(0.18f, 0.14f, 0.14f)),
                // legs
                floatArrayOf(-0.4f, 0.15f, 0.15f, 0.5f, 0.1f, 0.1f, *c(0.12f, 0.1f, 0.1f)),
                floatArrayOf(0.4f, 0.15f, 0.15f, 0.5f, 0.1f, 0.1f, *c(0.12f, 0.1f, 0.1f)),
                floatArrayOf(-0.4f, 0.15f, -0.15f, 0.5f, 0.1f, 0.1f, *c(0.12f, 0.1f, 0.1f)),
                floatArrayOf(0.4f, 0.15f, -0.15f, 0.5f, 0.1f, 0.1f, *c(0.12f, 0.1f, 0.1f)),
                // eyes red
                floatArrayOf(-0.1f, 0.4f, -0.62f, 0.1f, 0.08f, 0.05f, *c(0.9f, 0.15f, 0.1f)),
                floatArrayOf(0.1f, 0.4f, -0.62f, 0.1f, 0.08f, 0.05f, *c(0.9f, 0.15f, 0.1f))
            )
            MobType.ENDERMAN -> listOf(
                floatArrayOf(0f, 2.35f, 0f, 0.4f, 0.4f, 0.4f, *c(0.08f, 0.08f, 0.1f)),
                floatArrayOf(0f, 1.5f, 0f, 0.32f, 0.85f, 0.22f, *c(0.06f, 0.06f, 0.08f)),
                floatArrayOf(-0.22f, 1.7f, 0f, 0.12f, 0.9f, 0.12f, *c(0.06f, 0.06f, 0.08f)),
                floatArrayOf(0.22f, 1.7f, 0f, 0.12f, 0.9f, 0.12f, *c(0.06f, 0.06f, 0.08f)),
                floatArrayOf(-0.08f, 0f, 0f, 0.12f, 0.7f, 0.12f, *c(0.06f, 0.06f, 0.08f)),
                floatArrayOf(0.08f, 0f, 0f, 0.12f, 0.7f, 0.12f, *c(0.06f, 0.06f, 0.08f)),
                // purple eyes
                floatArrayOf(-0.1f, 2.4f, -0.2f, 0.1f, 0.08f, 0.05f, *c(0.7f, 0.2f, 0.9f)),
                floatArrayOf(0.1f, 2.4f, -0.2f, 0.1f, 0.08f, 0.05f, *c(0.7f, 0.2f, 0.9f))
            )
            MobType.COW -> listOf(
                floatArrayOf(0f, 0.85f, 0f, 0.7f, 0.55f, 1.0f, *c(0.45f, 0.28f, 0.15f)),
                floatArrayOf(0f, 1.15f, -0.55f, 0.45f, 0.4f, 0.4f, *c(0.45f, 0.28f, 0.15f)),
                floatArrayOf(0f, 1.0f, -0.75f, 0.35f, 0.25f, 0.2f, *c(0.95f, 0.95f, 0.92f)),
                // legs
                floatArrayOf(-0.22f, 0f, 0.3f, 0.16f, 0.5f, 0.16f, *c(0.35f, 0.22f, 0.12f)),
                floatArrayOf(0.22f, 0f, 0.3f, 0.16f, 0.5f, 0.16f, *c(0.35f, 0.22f, 0.12f)),
                floatArrayOf(-0.22f, 0f, -0.3f, 0.16f, 0.5f, 0.16f, *c(0.35f, 0.22f, 0.12f)),
                floatArrayOf(0.22f, 0f, -0.3f, 0.16f, 0.5f, 0.16f, *c(0.35f, 0.22f, 0.12f)),
                // horns
                floatArrayOf(-0.2f, 1.4f, -0.5f, 0.08f, 0.2f, 0.08f, *c(0.9f, 0.9f, 0.88f)),
                floatArrayOf(0.2f, 1.4f, -0.5f, 0.08f, 0.2f, 0.08f, *c(0.9f, 0.9f, 0.88f))
            )
            MobType.SHEEP -> listOf(
                floatArrayOf(0f, 0.75f, 0f, 0.6f, 0.5f, 0.85f, *c(0.95f, 0.95f, 0.95f)),
                floatArrayOf(0f, 0.95f, -0.5f, 0.4f, 0.35f, 0.35f, *c(0.95f, 0.95f, 0.95f)),
                floatArrayOf(0f, 0.85f, -0.65f, 0.28f, 0.22f, 0.18f, *c(0.95f, 0.7f, 0.75f)),
                floatArrayOf(-0.18f, 0f, 0.25f, 0.14f, 0.45f, 0.14f, *c(0.4f, 0.35f, 0.3f)),
                floatArrayOf(0.18f, 0f, 0.25f, 0.14f, 0.45f, 0.14f, *c(0.4f, 0.35f, 0.3f)),
                floatArrayOf(-0.18f, 0f, -0.25f, 0.14f, 0.45f, 0.14f, *c(0.4f, 0.35f, 0.3f)),
                floatArrayOf(0.18f, 0f, -0.25f, 0.14f, 0.45f, 0.14f, *c(0.4f, 0.35f, 0.3f))
            )
            MobType.PIG -> listOf(
                floatArrayOf(0f, 0.55f, 0f, 0.55f, 0.45f, 0.8f, *c(0.95f, 0.6f, 0.65f)),
                floatArrayOf(0f, 0.65f, -0.45f, 0.4f, 0.35f, 0.35f, *c(0.95f, 0.6f, 0.65f)),
                floatArrayOf(0f, 0.55f, -0.62f, 0.22f, 0.15f, 0.15f, *c(0.95f, 0.55f, 0.6f)),
                floatArrayOf(-0.16f, 0f, 0.22f, 0.14f, 0.35f, 0.14f, *c(0.9f, 0.55f, 0.6f)),
                floatArrayOf(0.16f, 0f, 0.22f, 0.14f, 0.35f, 0.14f, *c(0.9f, 0.55f, 0.6f)),
                floatArrayOf(-0.16f, 0f, -0.22f, 0.14f, 0.35f, 0.14f, *c(0.9f, 0.55f, 0.6f)),
                floatArrayOf(0.16f, 0f, -0.22f, 0.14f, 0.35f, 0.14f, *c(0.9f, 0.55f, 0.6f))
            )
            MobType.CHICKEN -> listOf(
                floatArrayOf(0f, 0.4f, 0f, 0.35f, 0.35f, 0.4f, *c(0.95f, 0.95f, 0.95f)),
                floatArrayOf(0f, 0.55f, -0.25f, 0.28f, 0.28f, 0.28f, *c(0.95f, 0.95f, 0.95f)),
                floatArrayOf(0f, 0.5f, -0.4f, 0.12f, 0.1f, 0.12f, *c(0.95f, 0.75f, 0.15f)),
                floatArrayOf(0f, 0.42f, -0.38f, 0.08f, 0.12f, 0.08f, *c(0.9f, 0.2f, 0.15f)),
                floatArrayOf(-0.08f, 0f, 0f, 0.08f, 0.25f, 0.08f, *c(0.95f, 0.8f, 0.15f)),
                floatArrayOf(0.08f, 0f, 0f, 0.08f, 0.25f, 0.08f, *c(0.95f, 0.8f, 0.15f)),
                // wing
                floatArrayOf(-0.22f, 0.4f, 0f, 0.08f, 0.2f, 0.25f, *c(0.9f, 0.9f, 0.9f)),
                floatArrayOf(0.22f, 0.4f, 0f, 0.08f, 0.2f, 0.25f, *c(0.9f, 0.9f, 0.9f))
            )
            MobType.WOLF -> listOf(
                floatArrayOf(0f, 0.5f, 0f, 0.4f, 0.4f, 0.7f, *c(0.85f, 0.85f, 0.88f)),
                floatArrayOf(0f, 0.65f, -0.4f, 0.35f, 0.32f, 0.32f, *c(0.85f, 0.85f, 0.88f)),
                floatArrayOf(0f, 0.55f, -0.55f, 0.2f, 0.15f, 0.18f, *c(0.75f, 0.75f, 0.78f)),
                // ears
                floatArrayOf(-0.12f, 0.9f, -0.35f, 0.1f, 0.15f, 0.08f, *c(0.85f, 0.85f, 0.88f)),
                floatArrayOf(0.12f, 0.9f, -0.35f, 0.1f, 0.15f, 0.08f, *c(0.85f, 0.85f, 0.88f)),
                // collar
                floatArrayOf(0f, 0.55f, -0.25f, 0.38f, 0.1f, 0.15f, *c(0.85f, 0.15f, 0.15f)),
                floatArrayOf(-0.12f, 0f, 0.2f, 0.12f, 0.35f, 0.12f, *c(0.8f, 0.8f, 0.82f)),
                floatArrayOf(0.12f, 0f, 0.2f, 0.12f, 0.35f, 0.12f, *c(0.8f, 0.8f, 0.82f)),
                floatArrayOf(-0.12f, 0f, -0.2f, 0.12f, 0.35f, 0.12f, *c(0.8f, 0.8f, 0.82f)),
                floatArrayOf(0.12f, 0f, -0.2f, 0.12f, 0.35f, 0.12f, *c(0.8f, 0.8f, 0.82f)),
                // tail
                floatArrayOf(0f, 0.55f, 0.45f, 0.1f, 0.1f, 0.3f, *c(0.85f, 0.85f, 0.88f))
            )
        }
    }
}

fun Entity.applyPhysics(dt: Float, world: World) {
    vy -= 18f * dt
    if (vy < -25f) vy = -25f

    x += vx * dt
    resolveAxis(world, 0)
    z += vz * dt
    resolveAxis(world, 2)
    y += vy * dt
    onGround = false
    resolveAxis(world, 1)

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
                val bMinX = bx.toFloat(); val bMaxX = bx + 1f
                val bMinY = by.toFloat(); val bMaxY = by + 1f
                val bMinZ = bz.toFloat(); val bMaxZ = bz + 1f
                val eMinX = x - halfW; val eMaxX = x + halfW
                val eMinY = y; val eMaxY = y + height
                val eMinZ = z - halfW; val eMaxZ = z + halfW
                if (eMaxX <= bMinX || eMinX >= bMaxX ||
                    eMaxY <= bMinY || eMinY >= bMaxY ||
                    eMaxZ <= bMinZ || eMinZ >= bMaxZ) continue
                when (axis) {
                    0 -> { if (vx > 0) x = bMinX - halfW else x = bMaxX + halfW; vx = 0f }
                    1 -> {
                        if (vy > 0) { y = bMinY - height; vy = 0f }
                        else { y = bMaxY; vy = 0f; onGround = true }
                    }
                    2 -> { if (vz > 0) z = bMinZ - halfW else z = bMaxZ + halfW; vz = 0f }
                }
            }
        }
    }
}

private fun floorCoord(v: Float): Int = kotlin.math.floor(v.toDouble()).toInt()
