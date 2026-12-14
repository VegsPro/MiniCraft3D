package com.vegspro.minicraft3d.render

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.vegspro.minicraft3d.game.BlockType
import com.vegspro.minicraft3d.game.Entity
import com.vegspro.minicraft3d.game.Mob
import com.vegspro.minicraft3d.game.Player
import com.vegspro.minicraft3d.game.World
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class VoxelRenderer(
    private val world: World,
    private val player: Player,
    private val mobs: List<Mob>,
    private val otherPlayers: () -> List<Entity>
) : GLSurfaceView.Renderer {

    private val mvpMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)

    private var program = 0
    private var positionHandle = 0
    private var colorHandle = 0
    private var mvpHandle = 0

    private val faceOffsets = arrayOf(
        floatArrayOf(0f,0f,1f, 0f,1f,1f, 0f,1f,0f, 0f,0f,1f, 0f,1f,0f, 0f,0f,0f),
        floatArrayOf(1f,0f,0f, 1f,1f,0f, 1f,1f,1f, 1f,0f,0f, 1f,1f,1f, 1f,0f,1f),
        floatArrayOf(0f,0f,0f, 1f,0f,0f, 1f,0f,1f, 0f,0f,0f, 1f,0f,1f, 0f,0f,1f),
        floatArrayOf(0f,1f,1f, 1f,1f,1f, 1f,1f,0f, 0f,1f,1f, 1f,1f,0f, 0f,1f,0f),
        floatArrayOf(0f,0f,0f, 0f,1f,0f, 1f,1f,0f, 0f,0f,0f, 1f,1f,0f, 1f,0f,0f),
        floatArrayOf(1f,0f,1f, 1f,1f,1f, 0f,1f,1f, 1f,0f,1f, 0f,1f,1f, 0f,0f,1f)
    )
    private val shade = floatArrayOf(0.7f, 0.85f, 0.5f, 1.0f, 0.65f, 0.75f)
    private val nx = intArrayOf(-1, 1, 0, 0, 0, 0)
    private val ny = intArrayOf(0, 0, -1, 1, 0, 0)
    private val nz = intArrayOf(0, 0, 0, 0, -1, 1)

    fun markDirty() {
        for (c in world.loadedChunks()) c.meshDirty = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.45f, 0.7f, 0.95f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        program = createProgram(VERT_SHADER, FRAG_SHADER)
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        colorHandle = GLES20.glGetAttribLocation(program, "aColor")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height.coerceAtLeast(1)
        Matrix.perspectiveM(projMatrix, 0, 70f, ratio, 0.1f, 200f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val eyeY = player.y + player.eyeHeight
        val dir = player.lookDir()
        Matrix.setLookAtM(
            viewMatrix, 0,
            player.x, eyeY, player.z,
            player.x + dir[0], eyeY + dir[1], player.z + dir[2],
            0f, 1f, 0f
        )
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // rebuild dirty chunks and draw
        for (chunk in world.loadedChunks()) {
            if (chunk.meshDirty) rebuildChunkMesh(chunk)
            val verts = chunk.meshVerts ?: continue
            if (chunk.meshCount <= 0) continue
            val buf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            buf.put(verts).position(0)
            GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 7 * 4, buf)
            GLES20.glEnableVertexAttribArray(positionHandle)
            buf.position(3)
            GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 7 * 4, buf)
            GLES20.glEnableVertexAttribArray(colorHandle)
            GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, chunk.meshCount)
        }

        // mobs with multi-part models, rotated by yaw
        for (mob in mobs) {
            if (mob.dead) continue
            drawMob(mob)
        }
        for (op in otherPlayers()) {
            drawBox(op.x, op.y + op.height / 2, op.z, op.width * 2, op.height, op.width * 2, floatArrayOf(0.2f, 0.5f, 1f, 1f), 0f)
        }
    }

    private fun rebuildChunkMesh(chunk: World.Chunk) {
        val list = ArrayList<Float>(8000)
        val baseX = chunk.cx * World.CHUNK_SIZE
        val baseZ = chunk.cz * World.CHUNK_SIZE
        for (lx in 0 until World.CHUNK_SIZE) {
            for (y in 0 until World.CHUNK_HEIGHT) {
                for (lz in 0 until World.CHUNK_SIZE) {
                    val id = chunk.blocks[(y * World.CHUNK_SIZE + lz) * World.CHUNK_SIZE + lx]
                    if (id == BlockType.AIR.id) continue
                    val block = BlockType.fromId(id)
                    if (!block.solid && block != BlockType.WATER) continue
                    val wx = baseX + lx
                    val wz = baseZ + lz
                    val col = block.color
                    for (f in 0..5) {
                        val neighbor = world.getBlock(wx + nx[f], y + ny[f], wz + nz[f])
                        val shouldDraw = if (block == BlockType.WATER) {
                            !neighbor.solid && neighbor != BlockType.WATER
                        } else !neighbor.solid
                        if (!shouldDraw) continue
                        val s = shade[f]
                        val face = faceOffsets[f]
                        for (v in 0 until 6) {
                            list.add(wx + face[v * 3])
                            list.add(y + face[v * 3 + 1])
                            list.add(wz + face[v * 3 + 2])
                            list.add(col[0] * s)
                            list.add(col[1] * s)
                            list.add(col[2] * s)
                            list.add(col[3])
                        }
                    }
                }
            }
        }
        chunk.meshCount = list.size / 7
        chunk.meshVerts = list.toFloatArray()
        chunk.meshDirty = false
    }

    private fun drawMob(mob: Mob) {
        val cosY = cos(mob.yaw)
        val sinY = sin(mob.yaw)
        for (p in mob.bodyParts()) {
            // p: ox, oy, oz, w, h, d, r, g, b
            val lx = p[0]; val ly = p[1]; val lz = p[2]
            // rotate around Y
            val rx = lx * cosY - lz * sinY
            val rz = lx * sinY + lz * cosY
            val cx = mob.x + rx
            val cy = mob.y + ly
            val cz = mob.z + rz
            drawBox(cx, cy, cz, p[3], p[4], p[5], floatArrayOf(p[6], p[7], p[8], 1f), mob.yaw)
        }
    }

    private fun drawBox(cx: Float, cy: Float, cz: Float, w: Float, h: Float, d: Float, color: FloatArray, yaw: Float = 0f) {
        val hw = w / 2f
        val hd = d / 2f
        val hh = h / 2f
        // axis-aligned for simplicity (yaw already applied to center for parts)
        val faces = arrayOf(
            floatArrayOf(-hw,-hh,hd, -hw,hh,hd, -hw,hh,-hd, -hw,-hh,hd, -hw,hh,-hd, -hw,-hh,-hd),
            floatArrayOf(hw,-hh,-hd, hw,hh,-hd, hw,hh,hd, hw,-hh,-hd, hw,hh,hd, hw,-hh,hd),
            floatArrayOf(-hw,-hh,-hd, hw,-hh,-hd, hw,-hh,hd, -hw,-hh,-hd, hw,-hh,hd, -hw,-hh,hd),
            floatArrayOf(-hw,hh,hd, hw,hh,hd, hw,hh,-hd, -hw,hh,hd, hw,hh,-hd, -hw,hh,-hd),
            floatArrayOf(-hw,-hh,-hd, -hw,hh,-hd, hw,hh,-hd, -hw,-hh,-hd, hw,hh,-hd, hw,-hh,-hd),
            floatArrayOf(hw,-hh,hd, hw,hh,hd, -hw,hh,hd, hw,-hh,hd, -hw,hh,hd, -hw,-hh,hd)
        )
        val sh = floatArrayOf(0.7f, 0.85f, 0.55f, 1f, 0.65f, 0.75f)
        val verts = FloatArray(6 * 6 * 7)
        var i = 0
        for (f in faces.indices) {
            val face = faces[f]
            val s = sh[f]
            for (v in 0 until 6) {
                verts[i++] = cx + face[v * 3]
                verts[i++] = cy + face[v * 3 + 1]
                verts[i++] = cz + face[v * 3 + 2]
                verts[i++] = color[0] * s
                verts[i++] = color[1] * s
                verts[i++] = color[2] * s
                verts[i++] = color[3]
            }
        }
        val buf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(verts).position(0)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 7 * 4, buf)
        buf.position(3)
        GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 7 * 4, buf)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    companion object {
        private const val VERT_SHADER = """
            uniform mat4 uMVP;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying vec4 vColor;
            void main() {
                gl_Position = uMVP * vec4(aPosition, 1.0);
                vColor = aColor;
            }
        """
        private const val FRAG_SHADER = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        fun createProgram(vert: String, frag: String): Int {
            val vs = loadShader(GLES20.GL_VERTEX_SHADER, vert)
            val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, frag)
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            return prog
        }

        private fun loadShader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            return shader
        }
    }
}
