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

/**
 * Simple OpenGL ES 2.0 voxel renderer.
 * Rebuilds mesh when blocks change. Optimized for small worlds.
 */
class VoxelRenderer(
    private val world: World,
    private val player: Player,
    private val mobs: List<Mob>,
    private val otherPlayers: () -> List<Entity>
) : GLSurfaceView.Renderer {

    private val mvpMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)

    private var program = 0
    private var positionHandle = 0
    private var colorHandle = 0
    private var mvpHandle = 0

    private var vertexBuffer: FloatBuffer? = null
    private var vertexCount = 0
    private var meshDirty = true

    // face vertices (pos + color) relative, 6 faces * 2 tris * 3 verts * 7 floats
    private val faceOffsets = arrayOf(
        // -X
        floatArrayOf(0f,0f,1f, 0f,1f,1f, 0f,1f,0f, 0f,0f,1f, 0f,1f,0f, 0f,0f,0f),
        // +X
        floatArrayOf(1f,0f,0f, 1f,1f,0f, 1f,1f,1f, 1f,0f,0f, 1f,1f,1f, 1f,0f,1f),
        // -Y
        floatArrayOf(0f,0f,0f, 1f,0f,0f, 1f,0f,1f, 0f,0f,0f, 1f,0f,1f, 0f,0f,1f),
        // +Y
        floatArrayOf(0f,1f,1f, 1f,1f,1f, 1f,1f,0f, 0f,1f,1f, 1f,1f,0f, 0f,1f,0f),
        // -Z
        floatArrayOf(0f,0f,0f, 0f,1f,0f, 1f,1f,0f, 0f,0f,0f, 1f,1f,0f, 1f,0f,0f),
        // +Z
        floatArrayOf(1f,0f,1f, 1f,1f,1f, 0f,1f,1f, 1f,0f,1f, 0f,1f,1f, 0f,0f,1f)
    )

    private val faceNormals = arrayOf(
        floatArrayOf(-1f,0f,0f), floatArrayOf(1f,0f,0f),
        floatArrayOf(0f,-1f,0f), floatArrayOf(0f,1f,0f),
        floatArrayOf(0f,0f,-1f), floatArrayOf(0f,0f,1f)
    )

    fun markDirty() { meshDirty = true }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.45f, 0.7f, 0.95f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        program = createProgram(VERT_SHADER, FRAG_SHADER)
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        colorHandle = GLES20.glGetAttribLocation(program, "aColor")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        rebuildMesh()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height
        Matrix.perspectiveM(projMatrix, 0, 70f, ratio, 0.1f, 120f)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (meshDirty) rebuildMesh()

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // camera from player eyes
        val eyeY = player.y + player.eyeHeight
        val dir = player.lookDir()
        Matrix.setLookAtM(
            viewMatrix, 0,
            player.x, eyeY, player.z,
            player.x + dir[0], eyeY + dir[1], player.z + dir[2],
            0f, 1f, 0f
        )
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // draw world mesh
        vertexBuffer?.let { buf ->
            buf.position(0)
            GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 7 * 4, buf)
            GLES20.glEnableVertexAttribArray(positionHandle)
            buf.position(3)
            GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 7 * 4, buf)
            GLES20.glEnableVertexAttribArray(colorHandle)
            GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        }

        // draw mobs as colored cubes
        for (mob in mobs) {
            if (mob.dead || mob.health <= 0) continue
            val col = if (mob.hurtFlash > 0f) floatArrayOf(1f, 0.3f, 0.3f, 1f) else mob.type.color
            drawBox(mob.x, mob.y, mob.z, mob.width * 2, mob.height, mob.width * 2, col)
        }
        // other players
        for (op in otherPlayers()) {
            drawBox(op.x, op.y, op.z, op.width * 2, op.height, op.width * 2, floatArrayOf(0.2f, 0.5f, 1f, 1f))
        }
    }

    private fun drawBox(cx: Float, cy: Float, cz: Float, w: Float, h: Float, d: Float, color: FloatArray) {
        val hw = w / 2f
        val verts = FloatArray(6 * 6 * 7)
        var i = 0
        val faces = arrayOf(
            // -X
            floatArrayOf(-hw,0f,d/2, -hw,h,d/2, -hw,h,-d/2, -hw,0f,d/2, -hw,h,-d/2, -hw,0f,-d/2),
            // +X
            floatArrayOf(hw,0f,-d/2, hw,h,-d/2, hw,h,d/2, hw,0f,-d/2, hw,h,d/2, hw,0f,d/2),
            // -Y
            floatArrayOf(-hw,0f,-d/2, hw,0f,-d/2, hw,0f,d/2, -hw,0f,-d/2, hw,0f,d/2, -hw,0f,d/2),
            // +Y
            floatArrayOf(-hw,h,d/2, hw,h,d/2, hw,h,-d/2, -hw,h,d/2, hw,h,-d/2, -hw,h,-d/2),
            // -Z
            floatArrayOf(-hw,0f,-d/2, -hw,h,-d/2, hw,h,-d/2, -hw,0f,-d/2, hw,h,-d/2, hw,0f,-d/2),
            // +Z
            floatArrayOf(hw,0f,d/2, hw,h,d/2, -hw,h,d/2, hw,0f,d/2, -hw,h,d/2, -hw,0f,d/2)
        )
        val shade = floatArrayOf(0.7f, 0.85f, 0.55f, 1f, 0.65f, 0.75f)
        for (f in faces.indices) {
            val face = faces[f]
            val s = shade[f]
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

    private fun rebuildMesh() {
        val list = ArrayList<Float>(world.sizeX * world.sizeZ * 20 * 42)
        val nx = intArrayOf(-1, 1, 0, 0, 0, 0)
        val ny = intArrayOf(0, 0, -1, 1, 0, 0)
        val nz = intArrayOf(0, 0, 0, 0, -1, 1)
        val shade = floatArrayOf(0.7f, 0.85f, 0.5f, 1.0f, 0.65f, 0.75f)

        for (x in 0 until world.sizeX) {
            for (y in 0 until world.sizeY) {
                for (z in 0 until world.sizeZ) {
                    val block = world.getBlock(x, y, z)
                    if (!block.solid && block != BlockType.WATER) continue
                    val col = block.color
                    for (f in 0..5) {
                        val ox = x + nx[f]
                        val oy = y + ny[f]
                        val oz = z + nz[f]
                        val neighbor = world.getBlock(ox, oy, oz)
                        val shouldDraw = if (block == BlockType.WATER) {
                            !neighbor.solid && neighbor != BlockType.WATER
                        } else {
                            !neighbor.solid
                        }
                        if (!shouldDraw) continue
                        val s = shade[f]
                        val face = faceOffsets[f]
                        for (v in 0 until 6) {
                            list.add(x + face[v * 3])
                            list.add(y + face[v * 3 + 1])
                            list.add(z + face[v * 3 + 2])
                            list.add(col[0] * s)
                            list.add(col[1] * s)
                            list.add(col[2] * s)
                            list.add(col[3])
                        }
                    }
                }
            }
        }
        vertexCount = list.size / 7
        val arr = list.toFloatArray()
        vertexBuffer = ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(arr)
        meshDirty = false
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
