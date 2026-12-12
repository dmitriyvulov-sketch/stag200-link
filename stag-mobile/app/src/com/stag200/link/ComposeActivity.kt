package com.stag200.link

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Современный экран STAG-200 Link на Jetpack Compose (Material 3). */
class ComposeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StagTheme { LinkScreen() } }
    }
}

private val BgTop = Color(0xFF0B1220)
private val BgBottom = Color(0xFF141C2B)
private val CardBg = Color(0xFF161F2E)
private val AccentGas = Color(0xFF1FA855)
private val AccentPetrol = Color(0xFF2F6FE4)
private val AccentRed = Color(0xFFD93025)
private val TextHi = Color(0xFFF2F6FF)
private val TextMid = Color(0xFF9FB0CC)

@Composable
fun StagTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentPetrol,
            background = BgTop,
            surface = CardBg,
            onSurface = TextHi
        ),
        content = content
    )
}

@Composable
fun LinkScreen() {
    var onGas by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // --- строка статуса + настройки
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (connected) "подключено" else "не подключено",
                        color = if (connected) AccentGas else TextMid,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Настройки", tint = TextHi)
                    }
                }

                // --- кнопка топлива
                Button(
                    onClick = { onGas = !onGas },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (onGas) AccentGas else AccentPetrol,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = if (onGas) "ГАЗ" else "БЕНЗИН",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // --- обороты
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardBg)
                ) {
                    Text(
                        "0 об/мин",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        color = TextHi,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // --- шкалы
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricRow("Давление газа", "—", 0f, Color(0xFF4DA3FF))
                            MetricRow("MAP (кПа)", "—", 0f, Color(0xFF2DD4BF))
                            MetricRow("Темп. газа (°C)", "—", 0f, Color(0xFFFFD400))
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricRow("Темп. редуктора", "—", 0f, Color(0xFFF5A623))
                            MetricRow("Напряжение (В)", "—", 0f, Color(0xFF33D17A))
                        }
                    }
                }

                // --- форсунки (компактно)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(4) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Dot(Color(0xFF3B82F6))
                                Text("0.00", color = TextHi, fontSize = 11.sp)
                                Dot(Color(0xFF22C55E))
                                Text("0.00", color = TextHi, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // --- карта топлива (растягивается на всё свободное место)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F141C))
                ) {
                    FuelMapStub()
                }

                // --- кнопка подключения
                Button(
                    onClick = { connected = !connected },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (connected) AccentGas else AccentRed,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = if (connected) "Подключено" else "Подключить",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (showSettings) {
                SettingsDialog(onClose = { showSettings = false })
            }
        }
    }
}

@Composable
fun Dot(color: Color) {
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun MetricRow(label: String, value: String, frac: Float, color: Color) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TextMid, fontSize = 12.sp)
            Text(value, color = TextHi, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(Color(0xFF232C3C))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun FuelMapStub() {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        // --- левая ось: множитель
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            listOf("2,5", "2", "1,5", "1", "0,5", "0").forEach {
                Text(it, color = TextMid, fontSize = 8.sp)
            }
        }
        Spacer(Modifier.size(3.dp))

        // --- поле графика
        Column(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    for (i in 0..30) {
                        val x = w * i / 30f
                        drawLine(
                            if (i % 5 == 0) Color(0xFF2E5A68) else Color(0xFF1B3540),
                            Offset(x, 0f), Offset(x, h), 1f
                        )
                    }
                    for (i in 0..5) {
                        val y = h * i / 5f
                        drawLine(
                            if (i % 1 == 0) Color(0xFF2E5A68) else Color(0xFF1B3540),
                            Offset(0f, y), Offset(w, y), 1f
                        )
                    }
                    // линия множителя = 1,0
                    drawLine(Color(0xFFF5A623), Offset(0f, h * 0.6f), Offset(w, h * 0.6f), 3f)
                    drawRect(Color(0xFF4A8A9A), topLeft = Offset.Zero, size = size, style = Stroke(width = 2f))
                }
                Text(
                    "нет данных — покатайтесь на газу",
                    color = TextMid,
                    fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            // --- ось X
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("0", "5", "10", "15", "20", "25", "30").forEach {
                    Text(it, color = TextMid, fontSize = 8.sp)
                }
            }
            Text(
                "Время впрыска [мс]",
                color = TextMid,
                fontSize = 8.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.size(3.dp))

        // --- правая ось: MAP
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("1,0", "0,8", "0,6", "0,4", "0,2", "0,0").forEach {
                Text(it, color = Color(0xFF6FA8C8), fontSize = 8.sp)
            }
        }
    }
}
@Composable
fun SettingsDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Настройки", color = TextHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Способ подключения: Bluetooth (BLU2P5)", color = TextMid, fontSize = 13.sp)
                Text("USB (кабель OTG)", color = TextMid, fontSize = 13.sp)
                Text("TCP (эмулятор, тест)", color = TextMid, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text("Ошибки ГБО: —", color = TextHi, fontSize = 13.sp)
                Text("Сообщения ЭБУ: —", color = TextMid, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("Закрыть") }
        }
    )
}
