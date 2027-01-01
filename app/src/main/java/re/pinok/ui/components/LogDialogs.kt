package re.pinok.ui.components

import androidx.compose.runtime.Composable

/**
 * Совместимость с PinoK_1: перенесённые экраны авторизации ссылаются на
 * плавающую кнопку логов (DraggableLogFab / LogViewerDialog / LogDialogState).
 * В Pinok TV экран просмотра логов не нужен — оставляем no-op заглушки.
 */
object LogDialogState {
    fun show() {}
    fun hide() {}
    fun toggle() {}
}

@Composable
fun DraggableLogFab(onClick: () -> Unit) {}

@Composable
fun LogViewerDialog() {}
