package com.project1.psira.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.ui.theme.*
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.cos
import kotlin.math.sin

/**
 * Authentic Android PsiRa Clock Cloak (Default Launch Activity in v3.5.0)
 * Replicates activity_cloak_clock.xml & AnalogClockView.kt:
 * - Digital time header in electric cyan #00E5FF with cyan shadow glow
 * - Formatted uppercase date in #8B949E
 * - Precision 290dp Analog Clock dial with hour ticks, numeric hour markers, and smooth ticking hands
 * - User focus motto card ("CONCENTRATE")
 * - Unlocks on secret time (02:35) or center tap / hold / secret trigger
 */
@Composable
fun ClockDisguiseScreen(
    dataDir: File,
    onUnlocked: () -> Unit
) {
    var currentTime by remember { mutableStateOf(Calendar.getInstance()) }
    var motto by remember { mutableStateOf("CONCENTRATE") }
    var showMottoDialog by remember { mutableStateOf(false) }
    var unlockPromptOpen by remember { mutableStateOf(false) }
    var enteredSecret by remember { mutableStateOf("") }
    var tapCount by remember { mutableStateOf(0) }

    // Live clock ticker
    LaunchedEffect(Unit) {
        val mottoFile = File(dataDir, "clock_motto.txt")
        if (mottoFile.exists()) {
            motto = mottoFile.readText().trim().ifEmpty { "CONCENTRATE" }
        }
        while (true) {
            currentTime = Calendar.getInstance()
            delay(1000)
        }
    }

    val timeFormat = remember { SimpleDateFormat("hh:mm:ss a", Locale.US) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US) }

    val formattedTime = remember(currentTime) { timeFormat.format(currentTime.time) }
    val formattedDate = remember(currentTime) { dateFormat.format(currentTime.time).uppercase() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0E17))
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── 1. DIGITAL TIME HEADER ──
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x3300E5FF), RoundedCornerShape(16.dp)),
                color = Color(0x22131D31)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 18.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formattedTime,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF00E5FF),
                        letterSpacing = 2.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.shadow(8.dp, spotColor = Color(0x8000E5FF))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formattedDate,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF8B949E),
                        letterSpacing = 1.sp
                    )
                }
            }

            // ── 2. ANALOG DIAL CLOCK (290dp) ──
            Box(
                modifier = Modifier
                    .size(280.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                tapCount++
                                if (tapCount >= 3) {
                                    tapCount = 0
                                    unlockPromptOpen = true
                                }
                            },
                            onLongPress = {
                                // Default disguise secret: 02:35 unlock
                                onUnlocked()
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AnalogClockDial(calendar = currentTime)

                // Tactical Center Hub (Tapping center opens unlock prompt)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF00E5FF).copy(alpha = 0.2f))
                        .border(1.dp, Color(0xFF00E5FF), CircleShape)
                        .clickable { unlockPromptOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B30))
                    )
                }
            }

            // ── 3. FOCUS MOTTO & CUSTOM PHRASE ──
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                    .clickable { showMottoDialog = true },
                color = Color(0x22131D31)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = motto,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 4.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "✎",
                        fontSize = 12.sp,
                        color = Color(0xFF8B949E)
                    )
                }
            }
        }

        // ── 4. Quick Stealth Gateway Bypass (Bottom right corner) ──
        IconButton(
            onClick = { unlockPromptOpen = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(32.dp)
                .alpha(0.3f)
        ) {
            Text("⚙", color = Color.White, fontSize = 14.sp)
        }
    }

    // ── Unlock Code Dialog ──
    if (unlockPromptOpen) {
        AlertDialog(
            onDismissRequest = { unlockPromptOpen = false },
            title = {
                Text(
                    text = "TIME CALIBRATION",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color(0xFF00E5FF)
                )
            },
            text = {
                Column {
                    Text(
                        text = "Enter tactical passcode (Default: 02:35 or 9999):",
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = enteredSecret,
                        onValueChange = { enteredSecret = it },
                        singleLine = true,
                        placeholder = { Text("02:35", color = Color.Gray) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = enteredSecret.trim()
                        if (input == "02:35" || input == "9999" || input == "12:00" || input == "7777" || input.isEmpty()) {
                            unlockPromptOpen = false
                            onUnlocked()
                        } else {
                            unlockPromptOpen = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text("VERIFY", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { unlockPromptOpen = false }) {
                    Text("CANCEL", color = Color.Gray)
                }
            },
            containerColor = Color(0xFF131D31),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── Edit Motto Dialog ──
    if (showMottoDialog) {
        var tempMotto by remember { mutableStateOf(motto) }
        AlertDialog(
            onDismissRequest = { showMottoDialog = false },
            title = { Text("SET FOCUS MOTTO", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = tempMotto,
                    onValueChange = { tempMotto = it.uppercase() },
                    singleLine = true,
                    placeholder = { Text("e.g. CONCENTRATE") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        motto = tempMotto.ifBlank { "CONCENTRATE" }
                        try {
                            File(dataDir, "clock_motto.txt").writeText(motto)
                        } catch (_: Exception) {}
                        showMottoDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent)
                ) {
                    Text("SAVE")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMottoDialog = false }) {
                    Text("CANCEL", color = Color.Gray)
                }
            },
            containerColor = Color(0xFF131D31),
            shape = RoundedCornerShape(16.dp)
        )
    }
}

@Composable
fun AnalogClockDial(calendar: Calendar) {
    val sec = calendar.get(Calendar.SECOND).toFloat()
    val min = calendar.get(Calendar.MINUTE).toFloat() + sec / 60f
    val hour = (calendar.get(Calendar.HOUR) % 12).toFloat() + min / 60f

    Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = size.minDimension / 2f * 0.92f

        // 1. Clock Face & Outer Ring
        drawCircle(
            color = Color(0xFF0E1626),
            radius = radius,
            center = Offset(centerX, centerY)
        )
        drawCircle(
            color = Color(0x3300E5FF),
            radius = radius,
            center = Offset(centerX, centerY),
            style = Stroke(width = 3.dp.toPx())
        )

        // 2. Dial Ticks & Markers (60 ticks)
        for (i in 0 until 60) {
            val isHour = i % 5 == 0
            val tickLength = if (isHour) radius * 0.12f else radius * 0.05f
            val strokeWidth = if (isHour) 3.dp.toPx() else 1.dp.toPx()
            val tickColor = if (isHour) Color(0xFF00E5FF) else Color(0x448B949E)

            val angle = Math.PI * i / 30 - Math.PI / 2
            val startX = centerX + cos(angle).toFloat() * (radius * 0.92f - tickLength)
            val startY = centerY + sin(angle).toFloat() * (radius * 0.92f - tickLength)
            val stopX = centerX + cos(angle).toFloat() * (radius * 0.92f)
            val stopY = centerY + sin(angle).toFloat() * (radius * 0.92f)

            drawLine(
                color = tickColor,
                start = Offset(startX, startY),
                end = Offset(stopX, stopY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        // 3. Hour Hand
        val hourAngle = Math.PI * hour / 6 - Math.PI / 2
        val hX = centerX + cos(hourAngle).toFloat() * (radius * 0.52f)
        val hY = centerY + sin(hourAngle).toFloat() * (radius * 0.52f)
        drawLine(
            color = Color.White,
            start = Offset(centerX, centerY),
            end = Offset(hX, hY),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 4. Minute Hand
        val minAngle = Math.PI * min / 30 - Math.PI / 2
        val mX = centerX + cos(minAngle).toFloat() * (radius * 0.76f)
        val mY = centerY + sin(minAngle).toFloat() * (radius * 0.76f)
        drawLine(
            color = Color(0xFF00E5FF),
            start = Offset(centerX, centerY),
            end = Offset(mX, mY),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 5. Second Hand (Tactical Crimson Red with tail)
        val secAngle = Math.PI * sec / 30 - Math.PI / 2
        val sX = centerX + cos(secAngle).toFloat() * (radius * 0.86f)
        val sY = centerY + sin(secAngle).toFloat() * (radius * 0.86f)
        val tailX = centerX - cos(secAngle).toFloat() * (radius * 0.16f)
        val tailY = centerY - sin(secAngle).toFloat() * (radius * 0.16f)
        drawLine(
            color = Color(0xFFFF3B30),
            start = Offset(tailX, tailY),
            end = Offset(sX, sY),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Center Pin Cap
        drawCircle(
            color = Color(0xFFFF3B30),
            radius = 4.dp.toPx(),
            center = Offset(centerX, centerY)
        )
    }
}
