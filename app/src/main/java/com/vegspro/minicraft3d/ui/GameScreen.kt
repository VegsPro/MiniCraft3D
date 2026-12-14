package com.vegspro.minicraft3d.ui

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vegspro.minicraft3d.game.BlockType
import com.vegspro.minicraft3d.game.GameEngine
import com.vegspro.minicraft3d.render.VoxelRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GameScreen(
    engine: GameEngine,
    playerName: String,
    isHost: Boolean,
    hostIp: String,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var fps by remember { mutableStateOf(0) }
    var chat by remember { mutableStateOf(listOf<String>()) }
    var showMenu by remember { mutableStateOf(false) }

    // joystick state
    var joyX by remember { mutableFloatStateOf(0f) }
    var joyY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val net = engine.setupNetwork(scope)
        if (isHost) net.startHost(playerName)
        else if (hostIp.isNotBlank()) net.startClient(playerName, hostIp)
        engine.start()
        while (true) {
            fps = engine.fps
            chat = engine.chatLog.toList()
            engine.moveForward = -joyY
            engine.moveStrafe = joyX
            delay(50)
        }
    }

    DisposableEffect(Unit) {
        onDispose { engine.stop() }
    }

    Box(Modifier.fillMaxSize()) {
        // OpenGL surface
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    val renderer = VoxelRenderer(
                        world = engine.world,
                        player = engine.player,
                        mobs = engine.mobs,
                        otherPlayers = { engine.network?.remotePlayers?.values?.toList() ?: emptyList() }
                    )
                    engine.renderer = renderer
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

                    var lastX = 0f
                    var lastY = 0f
                    setOnTouchListener { _, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                lastX = event.x
                                lastY = event.y
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (event.x > width / 2) {
                                    engine.lookDx += event.x - lastX
                                    engine.lookDy += event.y - lastY
                                }
                                lastX = event.x
                                lastY = event.y
                            }
                        }
                        true
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Crosshair
        Box(
            Modifier
                .align(Alignment.Center)
                .size(16.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape)
        )

        // HUD top
        Row(
            Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "FPS: $fps  HP: ${engine.player.health}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color.Black.copy(0.4f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showMenu = true }) {
                Text("Меню", color = Color.White)
            }
        }

        // Chat
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 40.dp, start = 8.dp)
                .width(220.dp)
        ) {
            chat.takeLast(5).forEach {
                Text(it, color = Color.White.copy(0.9f), fontSize = 11.sp)
            }
        }

        // Left joystick
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(24.dp)
                .size(120.dp)
                .clip(CircleShape)
                .background(Color.White.copy(0.15f))
                .border(1.dp, Color.White.copy(0.3f), CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { joyX = 0f; joyY = 0f },
                        onDragCancel = { joyX = 0f; joyY = 0f }
                    ) { change, drag ->
                        change.consume()
                        val max = 80f
                        joyX = (joyX + drag.x / max).coerceIn(-1f, 1f)
                        joyY = (joyY + drag.y / max).coerceIn(-1f, 1f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(0.5f))
            )
        }

        // Right buttons: jump, break, place
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            horizontalAlignment = Alignment.End
        ) {
            ActionBtn("Ломать") { engine.actionBreak = true }
            Spacer(Modifier.height(10.dp))
            ActionBtn("Ставить") { engine.actionPlace = true }
            Spacer(Modifier.height(10.dp))
            ActionBtn("Прыжок") { engine.jumpPressed = true }
            Spacer(Modifier.height(12.dp))
            // inventory
            Row {
                engine.player.inventory.forEachIndexed { i, type ->
                    val selected = i == engine.player.invIndex
                    Box(
                        Modifier
                            .size(36.dp)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) Color(0xFF38BDF8) else Color.DarkGray)
                            .border(1.dp, Color.White.copy(0.4f), RoundedCornerShape(4.dp))
                            .padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            type.name.take(2),
                            color = Color.White,
                            fontSize = 9.sp,
                            modifier = Modifier.pointerInput(i) {
                                // tap to select
                            }
                        )
                    }
                }
            }
            // quick select
            Row {
                TextButton(onClick = {
                    engine.player.invIndex =
                        (engine.player.invIndex - 1).mod(engine.player.inventory.size)
                }) { Text("<", color = Color.White) }
                TextButton(onClick = {
                    engine.player.invIndex =
                        (engine.player.invIndex + 1).mod(engine.player.inventory.size)
                }) { Text(">", color = Color.White) }
            }
        }

        if (showMenu) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .background(Color(0xFF121A2B), RoundedCornerShape(16.dp))
                        .padding(24.dp)
                ) {
                    Text("Пауза", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { showMenu = false }) { Text("Продолжить") }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onExit,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) { Text("Выйти в меню") }
                }
            }
        }
    }
}

@Composable
private fun ActionBtn(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.size(width = 100.dp, height = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(0.2f))
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

