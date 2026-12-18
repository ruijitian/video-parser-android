package com.example.videoparser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoparser.model.VideoPlatform
import com.haooz.nexioui.checkbox.Checkbox
import com.haooz.nexioui.surface.Surface
import com.haooz.nexioui.text.NexioText as Text
import com.haooz.nexioui.theme.NexioTheme
import okhttp3.OkHttpClient

/** The same cover, caption and selection control in author lists and image results. */
@Composable
internal fun MediaCoverCard(
    url: String?, platform: VideoPlatform, client: OkHttpClient,
    title: String, subtitle: String, enabled: Boolean,
    selected: Boolean, onToggle: () -> Unit, onOpen: () -> Unit,
    modifier: Modifier = Modifier, failure: String? = null
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().clip(AppUi.cardShape)) {
            Surface(onClick = onOpen, enabled = enabled, shape = AppUi.cardShape,
                modifier = Modifier.fillMaxWidth()) {
                Box {
                    VideoCoverPreview(url, platform, client, title,
                        aspect = 3f / 4f, maxEdge = 384, shape = AppUi.cardShape)
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000))))
                        .padding(start = 9.dp, end = 9.dp, top = 22.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(subtitle, maxLines = 1, style = NexioTheme.textStyles.footnote2,
                            color = Color.White.copy(alpha = 0.82f))
                        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            fontSize = AppUi.caption, color = Color.White)
                    }
                }
            }
            Surface(onClick = onToggle, enabled = enabled,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).semantics {
                    role = Role.Checkbox
                    contentDescription = "选择：$title"
                    toggleableState = ToggleableState(selected)
                }, shape = CircleShape, color = Color.Transparent, shadowElevation = 0.dp) {
                Checkbox(state = ToggleableState(selected), onClick = null,
                    enabled = enabled, modifier = Modifier.padding(3.dp))
            }
        }
        failure?.let {
            Text(it, Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                fontSize = AppUi.caption, color = NexioTheme.colorScheme.error)
        }
    }
}
