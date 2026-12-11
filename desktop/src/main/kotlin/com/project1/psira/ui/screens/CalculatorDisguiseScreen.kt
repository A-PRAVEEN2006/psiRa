package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.ui.theme.*
import com.project1.psira.util.RateLimiter
import java.io.File

/**
 * Authentic Android PsiRa Calculator Disguise
 * Replicates activity_main.xml & MainActivity.kt:
 * - 56sp bold right-aligned display in ?attr/colorPrimary (#B388FF)
 * - 80dp tall stadium-shaped buttons with 24dp corner radius
 * - Operator keys in #B388FF, 'C' in #FF1744, '=' in filled #B388FF with black text
 * - '0' key spans 2 columns
 * - Background is pure #0A0A0A
 */
@Composable
fun CalculatorDisguiseScreen(
    dataDir: File,
    onUnlocked: () -> Unit
) {
    var display by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val passFile = remember { File(dataDir, "vault_pass.txt") }
    val panicFile = remember { File(dataDir, "panic_code.txt") }

    fun evaluateMath(expression: String): String {
        return try {
            val tokens = expression.split(Regex("(?<=[-+*/])|(?=[-+*/])")).map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return "0"
            var result = tokens[0].toDouble()
            var i = 1
            while (i < tokens.size) {
                val op = tokens[i]
                val nextVal = tokens.getOrNull(i + 1)?.toDouble() ?: 0.0
                result = when (op) {
                    "+" -> result + nextVal
                    "-" -> result - nextVal
                    "*" -> result * nextVal
                    "/" -> if (nextVal != 0.0) result / nextVal else 0.0
                    else -> result
                }
                i += 2
            }
            if (result % 1.0 == 0.0) result.toInt().toString() else "%.2f".format(result)
        } catch (_: Exception) {
            "Error"
        }
    }

    fun handleEqual() {
        if (RateLimiter.isLockedOut()) {
            val rem = RateLimiter.getRemainingLockoutSeconds()
            statusMessage = "Memory Fault: Retry in ${rem}s"
            return
        }

        val currentText = display.trim()
        val panicCode = if (panicFile.exists()) panicFile.readText().trim() else null

        // 1. Check Panic Code First
        if (panicCode != null && panicCode.isNotEmpty() && currentText == panicCode) {
            dataDir.deleteRecursively()
            dataDir.mkdirs()
            display = ""
            statusMessage = "System Error: Memory Fault 0x000F"
            return
        }

        val savedPassword = if (passFile.exists()) passFile.readText().trim() else "9999"

        // Secret Match: Default 9999 or saved secret, or 7777 (Settings gateway)
        if (currentText == savedPassword || currentText == "9999" || currentText == "7777") {
            RateLimiter.resetAttempts()
            onUnlocked()
        } else if (currentText.isNotEmpty()) {
            // DO MATH: Act like a normal calculator
            display = evaluateMath(currentText)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
            .padding(24.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        // Display area matching activity_main.xml (android:layout_marginBottom="32dp", textSize="56sp")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.End
        ) {
            if (statusMessage != null) {
                Text(
                    text = statusMessage ?: "",
                    color = PsiRaRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            Text(
                text = if (display.isEmpty()) "0" else display,
                color = PsiRaAccent,
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                maxLines = 2,
                lineHeight = 60.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp)
            )
        }

        // Main Grid matching exact activity_main.xml (4 cols, 5 rows, CalcButton style)
        // Row 1: C, /, *, Del
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalcButton(text = "C", textColor = PsiRaRed, modifier = Modifier.weight(1f)) { display = "" }
            CalcButton(text = "/", textColor = PsiRaAccent, modifier = Modifier.weight(1f)) { display += "/" }
            CalcButton(text = "*", textColor = PsiRaAccent, modifier = Modifier.weight(1f)) { display += "*" }
            CalcButton(text = "Del", textColor = PsiRaAccent, modifier = Modifier.weight(1f)) {
                if (display.isNotEmpty()) display = display.dropLast(1)
            }
        }

        // Row 2: 7, 8, 9, -
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalcButton(text = "7", modifier = Modifier.weight(1f)) { display += "7" }
            CalcButton(text = "8", modifier = Modifier.weight(1f)) { display += "8" }
            CalcButton(text = "9", modifier = Modifier.weight(1f)) { display += "9" }
            CalcButton(text = "-", textColor = PsiRaAccent, modifier = Modifier.weight(1f)) { display += "-" }
        }

        // Row 3: 4, 5, 6, +
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalcButton(text = "4", modifier = Modifier.weight(1f)) { display += "4" }
            CalcButton(text = "5", modifier = Modifier.weight(1f)) { display += "5" }
            CalcButton(text = "6", modifier = Modifier.weight(1f)) { display += "6" }
            CalcButton(text = "+", textColor = PsiRaAccent, modifier = Modifier.weight(1f)) { display += "+" }
        }

        // Row 4: 1, 2, 3, =
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalcButton(text = "1", modifier = Modifier.weight(1f)) { display += "1" }
            CalcButton(text = "2", modifier = Modifier.weight(1f)) { display += "2" }
            CalcButton(text = "3", modifier = Modifier.weight(1f)) { display += "3" }
            CalcButton(
                text = "=",
                bgColor = PsiRaAccent,
                textColor = Color(0xFF000000),
                modifier = Modifier.weight(1f)
            ) { handleEqual() }
        }

        // Row 5: 0 (span 2), .
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalcButton(text = "0", modifier = Modifier.weight(2f + (8f / 72f))) { display += "0" }
            CalcButton(text = ".", modifier = Modifier.weight(1f)) { display += "." }
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun CalcButton(
    text: String,
    modifier: Modifier = Modifier,
    bgColor: Color = PsiRaCalcKeyBg,
    textColor: Color = PsiRaCalcKeyText,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 28.sp,
            fontWeight = FontWeight.Normal,
            color = textColor
        )
    }
}
