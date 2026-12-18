package com.example.videoparser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.text.NexioText as Text
import com.haooz.nexioui.theme.NexioTheme

@Composable
internal fun MediaCollectionHeader(
    title: String, summary: String, loadStatus: String,
    details: String? = null, author: String? = null,
    saveText: String, canSave: Boolean, enabled: Boolean, selectedCount: Int,
    saving: Boolean, onSave: () -> Unit, onStop: () -> Unit,
    onSelectAll: () -> Unit, onClearSelection: () -> Unit
) {
    val palette = LocalAppPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = NexioTheme.textStyles.title3, fontWeight = FontWeight.SemiBold,
                color = palette.mainText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary, fontSize = AppUi.caption, color = palette.mutedText,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            author?.let {
                Text(it, fontSize = AppUi.caption, color = palette.mutedText,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            details?.let {
                SelectionContainer {
                    Text(it, fontSize = AppUi.caption, color = palette.mutedText,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(loadStatus, fontSize = AppUi.caption, color = palette.mutedText,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(if (saving) "停止保存" else saveText, onClick = if (saving) onStop else onSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                enabled = saving || (enabled && canSave), colors = ButtonDefaults.buttonColorsPrimary())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextButton("全选", onClick = onSelectAll,
                    modifier = Modifier.weight(1f).heightIn(min = 40.dp), enabled = enabled)
                AppTextButton("取消", onClick = onClearSelection,
                    enabled = enabled && selectedCount > 0,
                    modifier = Modifier.weight(1f).heightIn(min = 40.dp))
            }
        }
    }
}

@Composable
internal fun <T> MediaCollectionGrid(
    entries: List<T>, key: (T) -> Any, modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    itemContent: @Composable (T) -> Unit
) {
    LazyVerticalGrid(columns = GridCells.Fixed(2), state = state,
        modifier = modifier.fillMaxWidth().clip(AppUi.cardShape),
        contentPadding = PaddingValues(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(entries, key = key) { itemContent(it) }
    }
}
