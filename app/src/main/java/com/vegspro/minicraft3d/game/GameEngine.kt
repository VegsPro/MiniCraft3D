package com.vegspro.minicraft3d.game

import android.util.Log
import com.vegspro.minicraft3d.net.LanNetwork
import com.vegspro.minicraft3d.render.VoxelRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

class GameEngine(
    private val scope: CoroutineScope,
    val seed: Long = 42L
) {
    val world = World(seed = seed)
    val player: Player
    val mobs = mutableListOf<Mob>()
    var renderer: VoxelRenderer? = null
    var network: LanNetwork? = null
    var controls = ControlSettings()

    var moveForward = 0f
    var moveStrafe = 0f
    var lookDx = 0f
    var lookDy = 0f
    var jumpPressed = false
    var jumpHeld = false
    var breakHeld = false
    var placePressed = false
    var attackPressed = false
    var breakProgress = 0f
    var breakTarget: World.RayHit? = null

    var chatLog = mutableListOf<String>()
    var fps = 0
    private var lastTime = System.nanoTime()
    private var frameCount = 0
    private var loopJob: Job? = null
    private val rng = Random(seed xor 0xC0FFEE)
    private var spawnTimer = 0f

    init {
        // load spawn area
        world.ensureLoaded(0f, 0f)
        val sx = 0
        val sz = 0
        val sy = world.surfaceY(sx, sz).toFloat() + 0.1f
        player = Player(sx + 0.5f, sy, sz + 0.5f)
        world.ensureLoaded(player.x, player.z)

        // initial mobs of all types
        spawnInitialMobs()
        onChat("Сид: $seed · бесконечный мир")
        onChat("Мобы: зомби, скелет, крипер, паук, эндермен, корова, овца, свинья, курица, волк")
    }

    private fun spawnInitialMobs() {
        val types = Mob.MobType.entries
        repeat(14) {
            val mx = rng.nextInt(-24, 25)
            val mz = rng.nextInt(-24, 25)
            world.ensureLoaded(mx.toFloat(), mz.toFloat())
            val my = world.surfaceY(mx, mz).toFloat()
            val type = types[rng.nextInt(types.size)]
            mobs.add(Mob(mx + 0.5f, my, mz + 0.5f, type))
        }
    }

    private fun trySpawnNearPlayer() {
        if (mobs.count { !it.dead } > 22) return
        val types = Mob.MobType.entries
        val angle = rng.nextFloat() * Math.PI.toFloat() * 2
        val dist = 18f + rng.nextFloat() * 12f
        val mx = (player.x + kotlin.math.sin(angle) * dist).toInt()
        val mz = (player.z + kotlin.math.cos(angle) * dist).toInt()
        world.ensureLoaded(mx.toFloat(), mz.toFloat())
        val my = world.surfaceY(mx, mz).toFloat()
        if (world.getBlock(mx, my.toInt(), mz).solid) return
        val type = types[rng.nextInt(types.size)]
        mobs.add(Mob(mx + 0.5f, my, mz + 0.5f, type))
    }

    fun start() {
        if (loopJob != null) return
        loopJob = scope.launch(Dispatchers.Default) {
            var last = System.nanoTime()
            while (isActive) {
                val now = System.nanoTime()
                val dt = ((now - last) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
                last = now
                tick(dt)
                delay(8)
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        network?.stop()
    }

    private fun tick(dt: Float) {
        world.ensureLoaded(player.x, player.z)

        val sens = 0.003f * controls.lookSensitivity
        val inv = if (controls.invertLook) -1f else 1f
        player.yaw += lookDx * sens
        player.pitch = (player.pitch + lookDy * sens * inv).coerceIn(-1.4f, 1.4f)
        lookDx = 0f
        lookDy = 0f

        val speed = if (player.onGround) 5.5f else 4f
        val sinY = kotlin.math.sin(player.yaw)
        val cosY = kotlin.math.cos(player.yaw)
        player.vx += (sinY * moveForward + cosY * moveStrafe) * speed * dt * 8f
        player.vz += (-cosY * moveForward + sinY * moveStrafe) * speed * dt * 8f

        if ((jumpPressed || jumpHeld) && player.onGround) {
            player.vy = 7.5f
            jumpPressed = false
        }

        if (controls.autoJump && player.onGround && (kotlin.math.abs(moveForward) > 0.3f || kotlin.math.abs(moveStrafe) > 0.3f)) {
            val dir = player.lookDir()
            val aheadX = (player.x + dir[0] * 0.8f).toInt()
            val aheadZ = (player.z + dir[2] * 0.8f).toInt()
            val footY = player.y.toInt()
            if (world.getBlock(aheadX, footY, aheadZ).solid && !world.getBlock(aheadX, footY + 1, aheadZ).solid) {
                player.vy = 7.5f
            }
        }

        player.applyPhysics(dt, world)
        if (player.attackCooldown > 0f) player.attackCooldown -= dt

        handleBreakPlaceAttack(dt)

        // mobs
        val iter = mobs.iterator()
        while (iter.hasNext()) {
            val mob = iter.next()
            if (mob.dead) {
                // keep corpse briefly then remove
                mob.hurtFlash -= dt
                if (mob.hurtFlash < -2f) iter.remove()
                continue
            }
            // despawn very far
            if (mob.distanceTo(player.x, player.y, player.z) > 80f) {
                iter.remove()
                continue
            }
            mob.updateAI(dt, world, rng, player)
            mob.applyPhysics(dt, world)
        }

        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = 8f + rng.nextFloat() * 6f
            trySpawnNearPlayer()
        }

        network?.sendPosition(player)

        frameCount++
        val t = System.nanoTime()
        if (t - lastTime >= 1_000_000_000L) {
            fps = frameCount
            frameCount = 0
            lastTime = t
        }
    }

    private fun handleBreakPlaceAttack(dt: Float) {
        val dir = player.lookDir()
        val eyeX = player.x
        val eyeY = player.y + player.eyeHeight
        val eyeZ = player.z

        if (attackPressed || breakHeld) {
            attackPressed = false
            val hitMob = findMobInCrosshair(eyeX, eyeY, eyeZ, dir)
            if (hitMob != null && player.attackCooldown <= 0f) {
                hitMob.hurt(4, dir[0], dir[2])
                player.attackCooldown = 0.35f
                if (hitMob.dead) onChat("${hitMob.type.label} побеждён!")
                breakProgress = 0f
                breakTarget = null
                return
            }
        }

        if (breakHeld) {
            val hit = world.raycast(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2])
            if (hit != null && world.getBlock(hit.x, hit.y, hit.z) != BlockType.BEDROCK) {
                val same = breakTarget?.let { it.x == hit.x && it.y == hit.y && it.z == hit.z } == true
                if (!same) {
                    breakTarget = hit
                    breakProgress = 0f
                }
                breakProgress += dt * 2.2f
                if (breakProgress >= 1f) {
                    world.setBlock(hit.x, hit.y, hit.z, BlockType.AIR)
                    renderer?.markDirty()
                    network?.sendBlockChange(hit.x, hit.y, hit.z, BlockType.AIR)
                    breakProgress = 0f
                    breakTarget = null
                }
            } else {
                breakProgress = 0f
                breakTarget = null
            }
        } else {
            breakProgress = 0f
            breakTarget = null
        }

        if (placePressed) {
            placePressed = false
            val hit = world.raycast(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2])
            if (hit != null) {
                val nx = when (hit.face) { 0 -> hit.x - 1; 1 -> hit.x + 1; else -> hit.x }
                val ny = when (hit.face) { 2 -> hit.y - 1; 3 -> hit.y + 1; else -> hit.y }
                val nz = when (hit.face) { 4 -> hit.z - 1; 5 -> hit.z + 1; else -> hit.z }
                if (world.getBlock(nx, ny, nz) == BlockType.AIR) {
                    val dx = (nx + 0.5f) - player.x
                    val dy = (ny + 0.5f) - (player.y + player.height / 2)
                    val dz = (nz + 0.5f) - player.z
                    if (dx * dx + dy * dy + dz * dz > 0.55f) {
                        val type = player.inventory.getOrElse(player.invIndex) { BlockType.DIRT }
                        world.setBlock(nx, ny, nz, type)
                        renderer?.markDirty()
                        network?.sendBlockChange(nx, ny, nz, type)
                    }
                }
            }
        }
    }

    private fun findMobInCrosshair(ox: Float, oy: Float, oz: Float, dir: FloatArray): Mob? {
        var best: Mob? = null
        var bestT = 5f
        for (mob in mobs) {
            if (mob.dead) continue
            val cx = mob.x
            val cy = mob.y + mob.height * 0.5f
            val cz = mob.z
            val toX = cx - ox; val toY = cy - oy; val toZ = cz - oz
            val t = toX * dir[0] + toY * dir[1] + toZ * dir[2]
            if (t < 0.3f || t > bestT) continue
            val px = ox + dir[0] * t
            val py = oy + dir[1] * t
            val pz = oz + dir[2] * t
            val dist = kotlin.math.sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy) + (pz - cz) * (pz - cz))
            val hitR = (mob.width + 0.35f).coerceAtLeast(0.5f)
            if (dist < hitR) {
                bestT = t
                best = mob
            }
        }
        return best
    }

    fun setupNetwork(scope: CoroutineScope): LanNetwork {
        val net = LanNetwork(
            scope = scope,
            onPlayerUpdate = { name, x, y, z, yaw, pitch ->
                val e = network?.remotePlayers?.getOrPut(name) {
                    Entity(x, y, z).also { onChat("$name в игре") }
                } ?: return@LanNetwork
                e.x = x; e.y = y; e.z = z; e.yaw = yaw; e.pitch = pitch
            },
            onBlockChange = { x, y, z, type ->
                world.setBlock(x, y, z, type)
                renderer?.markDirty()
            },
            onPlayerJoin = { name -> onChat("$name подключился") },
            onPlayerLeave = { name ->
                network?.remotePlayers?.remove(name)
                onChat("$name вышел")
            },
            onChat = { msg -> onChat(msg) },
            worldSeed = seed,
            hostName = { "Мир $seed" }
        )
        network = net
        return net
    }

    private fun onChat(msg: String) {
        chatLog.add(msg)
        if (chatLog.size > 30) chatLog.removeAt(0)
        Log.i("Game", msg)
    }
}
