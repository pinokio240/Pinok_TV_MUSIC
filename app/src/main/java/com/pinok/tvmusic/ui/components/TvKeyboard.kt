package com.pinok.tvmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import com.pinok.tvmusic.ui.tvClickable

const val KB_MODE_RU = 0
const val KB_MODE_EN = 1
const val KB_MODE_NUM = 2
const val KB_MODE_SYM = 3

fun kbRows(mode: Int, allowSymbols: Boolean = false): List<List<String>> = when (mode) {
    KB_MODE_RU -> listOf(
        listOf("А", "Б", "В", "Г", "Д", "Е", "Ё", "Ж", "З", "И", "Й", "К"),
        listOf("Л", "М", "Н", "О", "П", "Р", "С", "Т", "У", "Ф", "Х", "Ц"),
        listOf("Ч", "Ш", "Щ", "Ъ", "Ы", "Ь", "Э", "Ю", "Я", "␣", "Eng", "123"),
    )
    KB_MODE_EN -> listOf(
        listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L"),
        listOf("M", "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X"),
        listOf("Y", "Z", "␣", "Рус", "123"),
    )
    // #BROWSER-HEADERS: режим символов (для значений заголовков Sec-CH-UA и т.п.):
    // кавычки, точка с запятой, равно, двоеточие, запятая и др.
    KB_MODE_SYM -> listOf(
        listOf("\"", ";", "=", ":", ",", "-", ".", "_", "/", "?", "&", "+"),
        listOf("'", "(", ")", "*", "\\", "@", "#", "%", "!", "␣", "Рус", "Eng"),
    )
    else -> listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "."),
        if (allowSymbols) listOf("Рус", "Eng", "␣", "123", "Сим")
        else listOf("Рус", "Eng", "␣"),
    )
}

/**
 * Экранная клавиатура TV (по образцу клавиатуры поиска):
 * режимы Рус/Eng/123, до 12 клавиш в ряду. onKey получает символы, "␣" (пробел).
 * Клавиши-переключатели режимов обрабатываются внутри.
 */
@Composable
fun TvKeyboard(
    onKey: (String) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFirstFocused: (() -> Unit)? = null,
    keyHeight: Dp = 34.dp,
    allowSymbols: Boolean = false,
) {
    var mode by remember { mutableStateOf(KB_MODE_RU) }
    var firstFocused by remember { mutableStateOf(false) }
    val rows = kbRows(mode, allowSymbols)

    // Первичный фокус на первую клавишу (с повторами — окно/раскладка может
    // быть ещё не готовы сразу после появления клавиатуры).
    LaunchedEffect(Unit) {
        if (focusRequester != null) {
            repeat(20) {
                if (firstFocused) return@LaunchedEffect
                runCatching { focusRequester.requestFocus() }
                kotlinx.coroutines.delay(120)
            }
        }
    }
    // При смене режима ряды пересоздаются — возвращаем фокус на первую клавишу.
    LaunchedEffect(mode) {
        if (focusRequester != null) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEachIndexed { rowIndex, row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEachIndexed { colIndex, key ->
                    val isFirst = rowIndex == 0 && colIndex == 0
                    val isModeKey = key == "Рус" || key == "Eng" || key == "123" || key == "Сим"
                    val activeMode = isModeKey && (
                        (key == "Рус" && mode == KB_MODE_RU) ||
                            (key == "Eng" && mode == KB_MODE_EN) ||
                            (key == "123" && mode == KB_MODE_NUM) ||
                            (key == "Сим" && mode == KB_MODE_SYM)
                        )
                    var highlighted by remember { mutableStateOf(false) }
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        Modifier
                            .weight(if (key == "␣") 2f else 1f)
                            .height(keyHeight)
                            .then(
                                if (isFirst && focusRequester != null) {
                                    Modifier.focusRequester(focusRequester)
                                } else Modifier,
                            )
                            .onFocusChanged { s ->
                                highlighted = s.isFocused
                                if (s.isFocused) {
                                    FocusBridge.contentFocused = true
                                    if (isFirst && !firstFocused) {
                                        firstFocused = true
                                        onFirstFocused?.invoke()
                                    }
                                }
                            }
                            .tvClickable(shape = shape) {
                                when (key) {
                                    "Рус" -> mode = KB_MODE_RU
                                    "Eng" -> mode = KB_MODE_EN
                                    "123" -> mode = KB_MODE_NUM
                                    "Сим" -> mode = KB_MODE_SYM
                                    else -> onKey(key)
                                }
                            }
                            .then(
                                when {
                                    activeMode -> Modifier.background(VkBlue.copy(alpha = 0.55f), shape)
                                    isModeKey -> Modifier.background(SurfaceDark, shape)
                                    else -> Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (key == "␣") "Пробел" else key,
                            color = if (isModeKey && !activeMode) TextSecondary else Color.White,
                            fontSize = when {
                                key == "␣" -> 12.sp
                                key.length > 2 -> 12.sp
                                else -> 15.sp
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
