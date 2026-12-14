package com.vegspro.minicraft3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vegspro.minicraft3d.game.ControlSettings
import com.vegspro.minicraft3d.game.GameEngine
import kotlinx.coroutines.delay

@Composable
fun GameScreen(
    engine: GameEngine,
    playerName: String,
    isHost: Boolean,
    hostIp: String,
    controls: ControlSettings,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var fps by remember { mutableStateOf(0) }
    var chat by remember { mutableStateOf(listOf<String>()) }
    var showMenu by remember { mutableStateOf(false) }
    var breakProg by remember { mutableStateOf(0f) }
    var touchView by remember { mutableStateOf<TouchGameView?>(null) }
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        engine.controls = controls
        val net = engine.setupNetwork(scope)
        if (isHost) net.startHost(playerName)
        else if (hostIp.isNotBlank()) net.startClient(playerName, hostIp)
        engine.start()
        while (true) {
            fps = engine.fps
            chat = engine.chatLog.toList()
            breakProg = engine.breakProgress
            delay(50)
        }
    }

    DisposableEffect(Unit) {
        onDispose { engine.stop() }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { c ->
                TouchGameView(c, engine, controls).also { touchView = it }
            },
            modifier = Modifier.fillMaxSize(),
            update = { v -> touchView = v }
        )

        // Crosshair
        Box(
            Modifier
                .align(Alignment.Center)
                .size(18.dp)
                .border(1.5.dp, Color.White.copy(0.85f), CircleShape)
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .size(2.dp)
                .background(Color.White.copy(0.9f), CircleShape)
        )

        // Break progress
        if (breakProg > 0.05f) {
            LinearProgressIndicator(
                progress = { breakProg },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 40.dp)
                    .width(80.dp)
                    .height(4.dp),
                color = Color(0xFF4ADE80),
                trackColor = Color.White.copy(0.2f)
            )
        }

        // HUD top
        Row(
            Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "FPS: $fps  HP: ${engine.player.health}  Сид: ${engine.seed}",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color.Black.copy(0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showMenu = true }) {
                Text("Меню", color = Color.White)
            }
        }

        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 40.dp, start = 8.dp)
                .width(240.dp)
        ) {
            chat.takeLast(4).forEach {
                Text(it, color = Color.White.copy(0.9f), fontSize = 11.sp)
            }
        }

        // Joystick visual (left) — actual input is multi-touch on GL view
        if (controls.useJoystick) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(20.dp)
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(0.12f))
                    .border(1.dp, Color.White.copy(0.25f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(0.4f))
                )
            }
        }

        // PE-style buttons bottom-right: Jump, Break (hold), Place (tap)
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End
        ) {
            // Hotbar
            Row(Modifier.padding(bottom = 10.dp)) {
                engine.player.inventory.forEachIndexed { i, type ->
                    val selected = i == engine.player.invIndex
                    TextButton(
                        onClick = { engine.player.invIndex = i },
                        modifier = Modifier
                            .size(40.dp)
                            .padding(2.dp)
                            .background(
                                if (selected) Color(0xFF38BDF8) else Color(0xAA222222),
                                RoundedCornerShape(4.dp)
                            )
                    ) {
                        Text(type.name.take(2), color = Color.White, fontSize = 9.sp)
                    }
                }
            }

            Row {
                PeButton(
                    label = "Ломать",
                    color = Color(0xAAEF4444),
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            touchView?.let { tv ->
                                // will set all zones together below
                            }
                        }
                )
                Spacer(Modifier.width(10.dp))
                PeButton(label = "Ставить", color = Color(0xAA22C55E))
            }
            Spacer(Modifier.height(10.dp))
            PeButton(
                label = "⬆",
                color = Color(0xAA3B82F6),
                modifier = Modifier.size(64.dp)
            )
        }

        // Invisible overlay to report button screen positions to TouchGameView
        // Using a post-layout effect via onGloballyPositioned on a full overlay is complex;
        // approximate PE zones as bottom-right fractions of the view.
        LaunchedEffect(touchView, density) {
            while (true) {
                val tv = touchView
                if (tv != null && tv.width > 0) {
                    val w = tv.width.toFloat()
                    val h = tv.height.toFloat()
                    // Approximate PE layout (matches visual buttons)
                    // Jump: bottom-right circle-ish
                    val jumpL = w - dpToPx(80f, density)
                    val jumpT = h - dpToPx(80f, density)
                    val jumpR = w - dpToPx(12f, density)
                    val jumpB = h - dpToPx(12f, density)
                    // Break
                    val breakL = w - dpToPx(180f, density)
                    val breakT = h - dpToPx(140f, density)
                    val breakR = w - dpToPx(100f, density)
                    val breakB = h - dpToPx(90f, density)
                    // Place
                    val placeL = w - dpToPx(95f, density)
                    val placeT = h - dpToPx(140f, density)
                    val placeR = w - dpToPx(12f, density)
                    val placeB = h - dpToPx(90f, density)
                    tv.updateButtonZones(
                        jumpL, jumpT, jumpR, jumpB,
                        breakL, breakT, breakR, breakB,
                        placeL, placeT, placeR, placeB
                    )
                }
                delay(200)
            }
        }

        if (showMenu) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(0.75f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .background(Color(0xFF121A2B), RoundedCornerShape(16.dp))
                        .padding(24.dp)
                        .width(280.dp)
                ) {
                    Text("Пауза", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Сид: ${engine.seed}", color = Color.White.copy(0.6f), fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { showMenu = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Продолжить")
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onExit,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) { Text("Выйти в меню") }
                }
            }
        }
    }
}

@Composable
private fun PeButton(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .size(width = 72.dp, height = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .border(1.dp, Color.White.copy(0.3f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

private fun dpToPx(dp: Float, density: androidx.compose.ui.unit.Density): Float =
    with(density) { dp.dp.toPx() }
