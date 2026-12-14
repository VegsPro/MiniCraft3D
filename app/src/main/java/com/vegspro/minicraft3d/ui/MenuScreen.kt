package com.vegspro.minicraft3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MenuScreen(
    onHost: (name: String) -> Unit,
    onJoin: (name: String, ip: String) -> Unit,
    onSingle: (name: String) -> Unit
) {
    var name by remember { mutableStateOf("Player") }
    var ip by remember { mutableStateOf("192.168.1.") }
    var mode by remember { mutableStateOf("main") } // main, host, join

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
                .width(340.dp)
                .background(Color(0xCC121A2B), RoundedCornerShape(20.dp))
                .padding(28.dp)
        ) {
            Text(
                "MiniCraft 3D",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF4ADE80)
            )
            Text(
                "Voxel · LAN Wi‑Fi · Mobs",
                fontSize = 13.sp,
                color = Color.White.copy(0.6f)
            )
            Spacer(Modifier.height(24.dp))

            when (mode) {
                "main" -> {
                    MenuBtn("Одиночная игра") { onSingle(name.ifBlank { "Player" }) }
                    Spacer(Modifier.height(10.dp))
                    MenuBtn("Создать мир (хост)") { mode = "host" }
                    Spacer(Modifier.height(10.dp))
                    MenuBtn("Присоединиться") { mode = "join" }
                }
                "host" -> {
                    Field("Ник", name) { name = it }
                    Spacer(Modifier.height(12.dp))
                    MenuBtn("Запустить хост") { onHost(name.ifBlank { "Player" }) }
                    Spacer(Modifier.height(8.dp))
                    TextBtn("Назад") { mode = "main" }
                }
                "join" -> {
                    Field("Ник", name) { name = it }
                    Spacer(Modifier.height(8.dp))
                    Field("IP хоста", ip) { ip = it }
                    Spacer(Modifier.height(12.dp))
                    MenuBtn("Подключиться") {
                        onJoin(name.ifBlank { "Player" }, ip.trim())
                    }
                    Spacer(Modifier.height(8.dp))
                    TextBtn("Назад") { mode = "main" }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                "Управление: джойстик слева, взгляд — свайп справа.\nЛомать / Ставить / Прыжок — кнопки.",
                fontSize = 11.sp,
                color = Color.White.copy(0.45f),
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun MenuBtn(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E))
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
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
