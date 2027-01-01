package com.pinok.tvmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.components.EmptyBox
import com.pinok.tvmusic.ui.components.ErrorBox
import com.pinok.tvmusic.ui.components.LoadingBox
import com.pinok.tvmusic.ui.components.TrackListPane
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import com.pinok.tvmusic.ui.tvClickable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Экранная клавиатура поиска (компактная, влезает в TV-экран 360dp по высоте):
 *  - режимы: Рус / Eng / 123 (переключаются кнопками в нижнем ряду);
 *  - до 12 клавиш в ряду (weight(1f) — растягиваются по ширине);
 *  - в шапке: поле запроса + «⌫» + «Искать».
 */
private const val MODE_RU = 0
private const val MODE_EN = 1
private const val MODE_NUM = 2

private fun keyboardRows(mode: Int): List<List<String>> = when (mode) {
    MODE_RU -> listOf(
        listOf("А", "Б", "В", "Г", "Д", "Е", "Ё", "Ж", "З", "И", "Й", "К"),
        listOf("Л", "М", "Н", "О", "П", "Р", "С", "Т", "У", "Ф", "Х", "Ц"),
        listOf("Ч", "Ш", "Щ", "Ъ", "Ы", "Ь", "Э", "Ю", "Я", "␣", "Eng", "123"),
    )
    MODE_EN -> listOf(
        listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L"),
        listOf("M", "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X"),
        listOf("Y", "Z", "␣", "Рус", "123"),
    )
    else -> listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "."),
        listOf("Рус", "Eng", "␣"),
    )
}

@Composable
fun SearchScreen(onPlay: (List<VkTrack>, Int) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<VkTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchedQuery by remember { mutableStateOf("") }
    var serverOffset by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(MODE_RU) }
    var firstKeyFocused by remember { mutableStateOf(false) }
    val searchJob = remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val firstKeyFr = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { firstKeyFr.requestFocus() } }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = {
            runCatching { firstKeyFr.requestFocus() }
        }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    fun loadMoreResults() {
        val q = searchedQuery
        if (loadingMore || !hasMore || q.isEmpty()) return
        scope.launch {
            loadingMore = true
            try {
                val page = AppGraph.repository.search(q, 50, serverOffset)
                serverOffset += page.size
                results = (results + page).distinctBy { it.key }
                hasMore = page.isNotEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                loadingMore = false
            }
        }
    }

    fun launchSearch(q: String, debounce: Boolean) {
        searchJob.value?.cancel()
        val trimmed = q.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            error = null
            loading = false
            searchedQuery = ""
            serverOffset = 0
            hasMore = false
            return
        }
        searchJob.value = scope.launch {
            if (debounce) delay(450)
            loading = true
            error = null
            searchedQuery = trimmed
            serverOffset = 0
            hasMore = false
            results = emptyList()
            runCatching { AppGraph.repository.search(trimmed, 50, 0) }
                .onSuccess {
                    results = it
                    serverOffset = 50
                    hasMore = it.isNotEmpty()
                    loading = false
                }
                .onFailure {
                    // Отмена прошлого запроса при быстром вводе — не ошибка.
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    error = it.message ?: "Ошибка поиска"
                    results = emptyList()
                    loading = false
                }
        }
    }

    fun onKeyPress(key: String) {
        when (key) {
            "⌫" -> {
                if (query.isNotEmpty()) query = query.dropLast(1)
                launchSearch(query, debounce = true)
            }
            "Искать" -> launchSearch(query, debounce = false)
            "Рус" -> mode = MODE_RU
            "Eng" -> mode = MODE_EN
            "123" -> mode = MODE_NUM
            "␣" -> {
                if (query.length < 60) query += " "
                launchSearch(query, debounce = true)
            }
            else -> {
                if (query.length < 60) query += key
                launchSearch(query, debounce = true)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // Шапка: поле запроса + backspace + «Искать».
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Поиск",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceDark)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    query.ifBlank { "Введите название или исполнителя" },
                    color = if (query.isBlank()) TextSecondary else TextPrimary,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            KeyButton(
                label = "⌫",
                modifier = Modifier.width(58.dp).height(40.dp),
                onClick = { onKeyPress("⌫") },
            )
            Spacer(Modifier.width(8.dp))
            KeyButton(
                label = "Искать",
                primary = true,
                modifier = Modifier.width(96.dp).height(40.dp),
                onClick = { onKeyPress("Искать") },
            )
        }
        Spacer(Modifier.height(8.dp))

        // Клавиатура: 2–3 ряда по 12 клавиш (weight 1f), плюс режимы.
        val rows = keyboardRows(mode)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEachIndexed { rowIndex, row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.forEachIndexed { colIndex, key ->
                        val isFirst = rowIndex == 0 && colIndex == 0
                        val isModeKey = key == "Рус" || key == "Eng" || key == "123"
                        KeyButton(
                            label = if (key == "␣") "Пробел" else key,
                            symbol = key == "␣",
                            mode = isModeKey,
                            active = isModeKey && (
                                (key == "Рус" && mode == MODE_RU) ||
                                    (key == "Eng" && mode == MODE_EN) ||
                                    (key == "123" && mode == MODE_NUM)
                                ),
                            modifier = Modifier
                                .weight(if (key == "␣") 2f else 1f)
                                .height(38.dp)
                                .then(
                                    if (isFirst) Modifier.focusRequester(firstKeyFr) else Modifier,
                                )
                                .onFocusChanged { s ->
                                    if (s.isFocused) {
                                        FocusBridge.contentFocused = true
                                        if (isFirst) firstKeyFocused = true
                                    }
                                },
                            onClick = { onKeyPress(key) },
                        )
                    }
                }
            }
        }
        // При смене режима ряды пересоздаются — возвращаем фокус на первую клавишу.
        LaunchedEffect(mode) {
            runCatching { firstKeyFr.requestFocus() }
        }
        Spacer(Modifier.height(8.dp))

        // Результаты занимают оставшуюся высоту.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> LoadingBox("Ищем в VK…")
                error != null -> ErrorBox(error!!) { launchSearch(query, debounce = false) }
                searchedQuery.isNotEmpty() && results.isEmpty() -> EmptyBox("Ничего не найдено")
                results.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Результаты поиска появятся здесь",
                        color = TextSecondary,
                        fontSize = 16.sp,
                    )
                }
                else -> TrackListPane(
                    tracks = results,
                    onPlay = onPlay,
                    modifier = Modifier.fillMaxSize(),
                    requestInitialFocus = false,
                    loadingMore = loadingMore,
                    hasMore = hasMore,
                    onLoadMore = { loadMoreResults() },
                    endText = if (!loading && !hasMore && results.isNotEmpty()) "Это все результаты" else null,
                )
            }
        }
    }
}

@Composable
private fun KeyButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    mode: Boolean = false,
    active: Boolean = false,
    symbol: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .tvClickable(shape = shape, onClick = onClick)
            .then(
                when {
                    primary -> Modifier.background(VkBlue, shape)
                    active -> Modifier.background(VkBlue.copy(alpha = 0.55f), shape)
                    mode -> Modifier.background(SurfaceDark, shape)
                    else -> Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (mode && !active) TextSecondary else Color.White,
            fontSize = when {
                symbol -> 14.sp
                label.length > 2 -> 13.sp
                else -> 16.sp
            },
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
