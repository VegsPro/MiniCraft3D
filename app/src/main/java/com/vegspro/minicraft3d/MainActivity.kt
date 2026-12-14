package com.vegspro.minicraft3d

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.vegspro.minicraft3d.game.GameEngine
import com.vegspro.minicraft3d.ui.GameScreen
import com.vegspro.minicraft3d.ui.MenuScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF4ADE80),
                    background = Color(0xFF0B1220),
                    surface = Color(0xFF121A2B)
                )
            ) {
                Surface(Modifier.fillMaxSize()) {
                    var screen by remember { mutableStateOf("menu") }
                    var playerName by remember { mutableStateOf("Player") }
                    var isHost by remember { mutableStateOf(false) }
                    var hostIp by remember { mutableStateOf("") }
                    var engine by remember { mutableStateOf<GameEngine?>(null) }

                    when (screen) {
                        "menu" -> MenuScreen(
                            onHost = { name ->
                                playerName = name
                                isHost = true
                                hostIp = ""
                                engine = GameEngine(lifecycleScope)
                                screen = "game"
                            },
                            onJoin = { name, ip ->
                                playerName = name
                                isHost = false
                                hostIp = ip
                                engine = GameEngine(lifecycleScope)
                                screen = "game"
                            },
                            onSingle = { name ->
                                playerName = name
                                isHost = false
                                hostIp = ""
                                engine = GameEngine(lifecycleScope)
                                screen = "game"
                            }
                        )
                        "game" -> {
                            val eng = engine ?: return@Surface
                            GameScreen(
                                engine = eng,
                                playerName = playerName,
                                isHost = isHost,
                                hostIp = hostIp,
                                onExit = {
                                    eng.stop()
                                    engine = null
                                    screen = "menu"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
