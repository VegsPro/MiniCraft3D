package com.vegspro.minicraft3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vegspro.minicraft3d.game.ControlSettings
import com.vegspro.minicraft3d.game.World
import com.vegspro.minicraft3d.net.DiscoveredHost
import com.vegspro.minicraft3d.net.LanNetwork
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MenuScreen(
    controls: ControlSettings,
    onControlsChanged: (ControlSettings) -> Unit,
    onHost: (name: String, seed: Long) -> Unit,
    onJoin: (name: String, ip: String) -> Unit,
    onSingle: (name: String, seed: Long) -> Unit
) {
    var name by remember { mutableStateOf("Player") }
    var seedText by remember { mutableStateOf("42") }
    var mode by remember { mutableStateOf("main") }
    var hosts by remember { mutableStateOf(listOf<DiscoveredHost>()) }
    var scanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0B1220), Color(0xFF1A2A40), Color(0xFF0B1220))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .width(360.dp)
                .heightIn(max = 560.dp)
                .background(Color(0xCC121A2B), RoundedCornerShape(20.dp))
                .padding(24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("MiniCraft 3D", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4ADE80))
            Text("Сид · LAN-поиск · PE-управление", fontSize = 12.sp, color = Color.White.copy(0.55f))
            Spacer(Modifier.height(18.dp))

            when (mode) {
                "main" -> {
                    MenuBtn("Одиночная игра") { mode = "single" }
                    Spacer(Modifier.height(8.dp))
                    MenuBtn("Создать мир (хост)") { mode = "host" }
                    Spacer(Modifier.height(8.dp))
                    MenuBtn("Найти миры в Wi‑Fi") { mode = "join" }
                    Spacer(Modifier.height(8.dp))
                    MenuBtn("Настройки управления", color = Color(0xFF3B82F6)) { mode = "settings" }
                }
                "single", "host" -> {
                    Field("Ник", name) { name = it }
                    Spacer(Modifier.height(8.dp))
                    Field("Сид", seedText) { seedText = it.filter { c -> c.isDigit() || c == '-' }.take(18) }
                    Spacer(Modifier.height(10.dp))
                    Text("Готовые сиды:", color = Color.White.copy(0.6f), fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    World.PRESET_SEEDS.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { s ->
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .background(Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                        .border(1.dp, Color.White.copy(0.15f), RoundedCornerShape(8.dp))
                                        .clickable { seedText = s.seed.toString() }
                                        .padding(8.dp)
                                ) {
                                    Column {
                                        Text(s.name, color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${s.seed}", color = Color.White.copy(0.5f), fontSize = 10.sp)
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    MenuBtn(if (mode == "host") "Запустить хост" else "Играть") {
                        val seed = seedText.toLongOrNull() ?: 42L
                        val n = name.ifBlank { "Player" }
                        if (mode == "host") onHost(n, seed) else onSingle(n, seed)
                    }
                    Spacer(Modifier.height(6.dp))
                    TextBtn("Назад") { mode = "main" }
                }
                "join" -> {
                    Field("Ник", name) { name = it }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MenuBtn(
                            if (scanning) "Поиск…" else "Сканировать Wi‑Fi",
                            color = Color(0xFF0EA5E9),
                            enabled = !scanning
                        ) {
                            scanning = true
                            hosts = emptyList()
                            scope.launch {
                                val net = LanNetwork(
                                    scope = scope,
                                    onPlayerUpdate = { _, _, _, _, _, _ -> },
                                    onBlockChange = { _, _, _, _ -> },
                                    onPlayerJoin = {},
                                    onPlayerLeave = {},
                                    onChat = {}
                                )
                                net.startDiscovery(scope)
                                delay(2800)
                                hosts = net.discoveredHosts.values.sortedByDescending { it.lastSeen }
                                scanning = false
                            }
                        }
                        if (scanning) {
                            Spacer(Modifier.width(10.dp))
                            CircularProgressIndicator(Modifier.width(24.dp).height(24.dp), color = Color(0xFF38BDF8), strokeWidth = 2.dp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (hosts.isEmpty() && !scanning) {
                        Text("Миры не найдены. Создайте хост на другом устройстве в той же Wi‑Fi.", color = Color.White.copy(0.5f), fontSize = 12.sp)
                    }
                    LazyColumn(Modifier.heightIn(max = 200.dp)) {
                        items(hosts) { h ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .background(Color(0xFF1E293B), RoundedCornerShape(10.dp))
                                    .clickable {
                                        onJoin(name.ifBlank { "Player" }, h.ip)
                                    }
                                    .padding(12.dp)
                            ) {
                                Column {
                                    Text(h.name, color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                                    Text("${h.ip} · сид ${h.seed}", color = Color.White.copy(0.55f), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextBtn("Назад") { mode = "main" }
                }
                "settings" -> {
                    Text("Управление", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    SettingRow("Джойстик слева", controls.useJoystick) {
                        val c = controls.copy(useJoystick = it)
                        onControlsChanged(c)
                        c.save(ctx)
                    }
                    SettingRow("Инверсия взгляда Y", controls.invertLook) {
                        val c = controls.copy(invertLook = it)
                        onControlsChanged(c)
                        c.save(ctx)
                    }
                    SettingRow("Автопрыжок (как PE)", controls.autoJump) {
                        val c = controls.copy(autoJump = it)
                        onControlsChanged(c)
                        c.save(ctx)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Чувствительность камеры: ${"%.1f".format(controls.lookSensitivity)}", color = Color.White.copy(0.7f), fontSize = 13.sp)
                    Row {
                        TextBtn("−") {
                            val c = controls.copy(lookSensitivity = (controls.lookSensitivity - 0.2f).coerceIn(0.4f, 2.5f))
                            onControlsChanged(c)
                            c.save(ctx)
                        }
                        TextBtn("+") {
                            val c = controls.copy(lookSensitivity = (controls.lookSensitivity + 0.2f).coerceIn(0.4f, 2.5f))
                            onControlsChanged(c)
                            c.save(ctx)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "PE-режим: удерживайте «Ломать» чтобы копать / бить моба.\n«Ставить» — тап. Левая половина экрана — ходьба, правая — взгляд. Multi-touch.",
                        color = Color.White.copy(0.45f),
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    TextBtn("Назад") { mode = "main" }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MenuBtn(
    text: String,
    color: Color = Color(0xFF22C55E),
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color)
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun TextBtn(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        elevation = null
    ) {
        Text(text, color = Color.White.copy(0.7f))
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = Color(0xFF38BDF8),
            unfocusedBorderColor = Color.White.copy(0.3f),
            focusedLabelColor = Color(0xFF38BDF8),
            unfocusedLabelColor = Color.White.copy(0.5f),
            cursorColor = Color(0xFF38BDF8)
        )
    )
}
