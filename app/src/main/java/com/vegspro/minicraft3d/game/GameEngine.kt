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
    private val scope: CoroutineScope
) {
    val world = World(seed = 42L)
    val player: Player
    val mobs = mutableListOf<Mob>()
    var renderer: VoxelRenderer? = null
    var network: LanNetwork? = null

    // input
    var moveForward = 0f
    var moveStrafe = 0f
    var lookDx = 0f
    var lookDy = 0f
    var jumpPressed = false
    var actionBreak = false
    var actionPlace = false

    var chatLog = mutableListOf<String>()
    var fps = 0
    private var lastTime = System.nanoTime()
    private var frameCount = 0
    private var loopJob: Job? = null
    private val rng = Random(System.currentTimeMillis())

    init {
        val sx = world.sizeX / 2
        val sz = world.sizeZ / 2
        val sy = world.surfaceY(sx, sz).toFloat() + 0.1f
        player = Player(sx.toFloat() + 0.5f, sy, sz.toFloat() + 0.5f)

        // spawn some mobs
        repeat(8) {
            val mx = rng.nextInt(8, world.sizeX - 8)
            val mz = rng.nextInt(8, world.sizeZ - 8)
            val my = world.surfaceY(mx, mz).toFloat()
            val type = Mob.MobType.entries[rng.nextInt(Mob.MobType.entries.size)]
            mobs.add(Mob(mx + 0.5f, my, mz + 0.5f, type))
        }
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
                delay(8) // ~120 max
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        network?.stop()
    }

    private fun tick(dt: Float) {
        // look
        player.yaw += lookDx * 0.003f
        player.pitch = (player.pitch + lookDy * 0.003f).coerceIn(-1.4f, 1.4f)
        lookDx = 0f
        lookDy = 0f

        // movement relative to yaw
        val speed = if (player.onGround) 5.5f else 4f
        val sinY = kotlin.math.sin(player.yaw)
        val cosY = kotlin.math.cos(player.yaw)
        player.vx += (sinY * moveForward + cosY * moveStrafe) * speed * dt * 8f
        player.vz += (-cosY * moveForward + sinY * moveStrafe) * speed * dt * 8f

        if (jumpPressed && player.onGround) {
            player.vy = 7.5f
            jumpPressed = false
        }

        player.applyPhysics(dt, world)

        // actions
        if (actionBreak) {
            actionBreak = false
            val dir = player.lookDir()
            val hit = world.raycast(
                player.x, player.y + player.eyeHeight, player.z,
                dir[0], dir[1], dir[2]
            )
            if (hit != null && world.getBlock(hit.x, hit.y, hit.z) != BlockType.BEDROCK) {
                world.setBlock(hit.x, hit.y, hit.z, BlockType.AIR)
                renderer?.markDirty()
                network?.sendBlockChange(hit.x, hit.y, hit.z, BlockType.AIR)
            }
        }
        if (actionPlace) {
            actionPlace = false
            val dir = player.lookDir()
            val hit = world.raycast(
                player.x, player.y + player.eyeHeight, player.z,
                dir[0], dir[1], dir[2]
            )
            if (hit != null) {
                val nx = when (hit.face) {
                    0 -> hit.x - 1; 1 -> hit.x + 1; else -> hit.x
                }
                val ny = when (hit.face) {
                    2 -> hit.y - 1; 3 -> hit.y + 1; else -> hit.y
                }
                val nz = when (hit.face) {
                    4 -> hit.z - 1; 5 -> hit.z + 1; else -> hit.z
                }
                if (world.getBlock(nx, ny, nz) == BlockType.AIR) {
                    // don't place inside player
                    val dx = (nx + 0.5f) - player.x
                    val dy = (ny + 0.5f) - (player.y + player.height / 2)
                    val dz = (nz + 0.5f) - player.z
                    if (dx * dx + dy * dy + dz * dz > 0.6f) {
                        val type = player.inventory.getOrElse(player.invIndex) { BlockType.DIRT }
                        world.setBlock(nx, ny, nz, type)
                        renderer?.markDirty()
                        network?.sendBlockChange(nx, ny, nz, type)
                    }
                }
            }
        }

        // mobs
        for (mob in mobs) {
            if (mob.health <= 0) continue
            mob.updateAI(dt, world, rng)
            mob.applyPhysics(dt, world)
        }

        // network position
        network?.sendPosition(player)

        // fps
        frameCount++
        val t = System.nanoTime()
        if (t - lastTime >= 1_000_000_000L) {
            fps = frameCount
            frameCount = 0
            lastTime = t
        }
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
            onChat = { msg -> onChat(msg) }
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
