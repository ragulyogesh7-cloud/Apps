package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun CalculatorScreen(
    onUnlock: () -> Unit
) {
    var displayInput by remember { mutableStateOf("") }
    var displayResult by remember { mutableStateOf("") }

    // Helper to evaluate mathematical expression
    fun evaluate(expression: String): String {
        if (expression.isBlank()) return ""
        try {
            val cleanExpr = expression
                .replace("×", "*")
                .replace("÷", "/")
                .replace(" ", "")
            
            // Basic math evaluation
            val result = MathEval().eval(cleanExpr)
            return if (result % 1.0 == 0.0) {
                result.toLong().toString()
            } else {
                String.format(Locale.US, "%.6f", result).trimEnd('0').trimEnd('.')
            }
        } catch (e: Exception) {
            return "Error"
        }
    }

    // Function to handle button presses
    fun handleInput(symbol: String) {
        when (symbol) {
            "C" -> {
                displayInput = ""
                displayResult = ""
            }
            "DEL" -> {
                if (displayInput.isNotEmpty()) {
                    displayInput = displayInput.dropLast(1)
                }
            }
            "=" -> {
                if (displayInput == "24466889") {
                    onUnlock()
                    return
                }
                if (displayInput.isNotEmpty()) {
                    val res = evaluate(displayInput)
                    if (res != "Error") {
                        displayResult = res
                    } else {
                        displayResult = "Error"
                    }
                }
            }
            else -> {
                // If it's a number/operator, append it
                displayInput += symbol
                
                // Real-time secret-code check as the user types
                if (displayInput == "24466889") {
                    onUnlock()
                    return
                }
            }
        }
    }

    // Modern Dark theme colors matching the main screen recorder style
    val calcBackground = Color(0xFF121214)
    val displayAreaBackground = Color(0xFF1C1B1F)
    val numberButtonColor = Color(0xFF2B2930)
    val operatorButtonColor = Color(0xFF49454F)
    val equalButtonColor = Color(0xFFD0BCFF)
    val textLight = Color(0xFFE6E1E5)
    val textPurple = Color(0xFFD0BCFF)
    val textDark = Color(0xFF21005D)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(calcBackground)
            .safeDrawingPadding()
    ) {
        // Display Area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(displayAreaBackground)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = displayInput.ifEmpty { "0" },
                color = textLight,
                fontSize = 42.sp,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.SansSerif,
                textAlign = TextAlign.End,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 48.sp,
                modifier = Modifier.fillMaxWidth()
            )
            
            if (displayResult.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "= $displayResult",
                    color = textPurple,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = FontFamily.SansSerif,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Keypad Area
        val buttons = listOf(
            listOf("C", "(", ")", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "DEL", "=")
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(calcBackground)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            for (row in buttons) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (symbol in row) {
                        val isOperator = symbol in listOf("÷", "×", "-", "+", "(", ")")
                        val isEquals = symbol == "="
                        val isClearOrDel = symbol in listOf("C", "DEL")

                        val btnBgColor = when {
                            isEquals -> equalButtonColor
                            isOperator -> operatorButtonColor
                            isClearOrDel -> Color(0xFF37353B)
                            else -> numberButtonColor
                        }

                        val btnTextColor = when {
                            isEquals -> textDark
                            isOperator -> textPurple
                            isClearOrDel -> Color(0xFFF2B8B5)
                            else -> textLight
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(btnBgColor)
                                .clickable { handleInput(symbol) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = symbol,
                                color = btnTextColor,
                                fontSize = 24.sp,
                                fontWeight = if (isOperator || isEquals || isClearOrDel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

// Compact Pure Kotlin Mathematical Expression Parser
class MathEval {
    fun eval(str: String): Double {
        return object : Any() {
            var pos = -1
            var ch = 0

            fun nextChar() {
                ch = if (++pos < str.length) str[pos].code else -1
            }

            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) {
                    nextChar()
                    return true
                }
                return false
            }

            fun parse(): Double {
                nextChar()
                val x = parseExpression()
                if (pos < str.length) throw RuntimeException("Unexpected: " + ch.toChar())
                return x
            }

            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    if (eat('+'.code)) x += parseTerm() // addition
                    else if (eat('-'.code)) x -= parseTerm() // subtraction
                    else return x
                }
            }

            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    if (eat('*'.code)) x *= parseFactor() // multiplication
                    else if (eat('/'.code)) {
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        x /= divisor // division
                    }
                    else return x
                }
            }

            fun parseFactor(): Double {
                if (eat('+'.code)) return +parseFactor() // unary plus
                if (eat('-'.code)) return -parseFactor() // unary minus

                var x: Double
                val startPos = pos
                if (eat('('.code)) { // parentheses
                    x = parseExpression()
                    if (!eat(')'.code)) throw RuntimeException("Missing ')'")
                } else if ((ch >= '0'.code && ch <= '9'.code) || ch == '.'.code) { // numbers
                    while ((ch >= '0'.code && ch <= '9'.code) || ch == '.'.code) nextChar()
                    x = str.substring(startPos, pos).toDouble()
                } else {
                    throw RuntimeException("Unexpected: " + ch.toChar())
                }

                return x
            }
        }.parse()
    }
}
