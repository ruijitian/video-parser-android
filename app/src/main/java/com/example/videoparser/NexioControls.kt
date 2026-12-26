package com.example.videoparser

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalView
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import com.haooz.nexioui.bottombar.BottomBar
import com.haooz.nexioui.bottombar.BottomBarItem
import com.haooz.nexioui.dropdown.DropdownEntry
import com.haooz.nexioui.dropdown.DropdownItem
import com.haooz.nexioui.dropdown.OptionDropdownMenu
import com.haooz.nexioui.button.Button as NexioButton
import com.haooz.nexioui.button.ButtonColors
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.button.FlatTextButton
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.textfield.TextField
import androidx.compose.ui.text.style.TextAlign
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.ContactsCircle
import com.haooz.nexioui.icon.extended.FileDownloads
import com.haooz.nexioui.icon.extended.Home
import com.haooz.nexioui.icon.extended.ChevronBackward
import com.haooz.nexioui.icon.basic.Close
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCanvasBackdrop
import com.haooz.softglass.backdrop.backdrops.LayerBackdrop
import androidx.compose.foundation.background
import com.haooz.nexioui.overlaydialog.OverlayDialog
import com.haooz.nexioui.overlaydialog.DialogDefaults
import com.haooz.nexioui.card.CardDefaults
import com.haooz.nexioui.progressiveblurtopbar.ProgressiveBlurTopBar
import com.haooz.nexioui.topappbar.CollapsibleTopAppBar
import com.haooz.nexioui.topappbar.SharedScrollBehavior
import com.haooz.nexioui.topbarmaterial.rememberTopBarMaterialState
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.shape.ContinuousRoundedRectangle

internal val LocalPageBackdrop = staticCompositionLocalOf<GlassBackdrop> {
    error("A page backdrop must be provided by the app shell")
}

/** Inline glass must never sample the layer that is recording that same glass. */
@Composable
internal fun AppBackdropContent(
    backdrop: LayerBackdrop,
    background: Color,
    modifier: Modifier = Modifier,
    contentAlignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val canvas = rememberCanvasBackdrop { drawRect(background) }
    Box(modifier.layerBackdrop(backdrop).background(background), contentAlignment = contentAlignment) {
        CompositionLocalProvider(LocalPageBackdrop provides canvas) { content() }
    }
}

@Composable
internal fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors()
) {
    NexioButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minWidth = 56.dp,
        minHeight = 40.dp,
        colors = colors,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        NexioText(text, style = NexioTheme.textStyles.button, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    FlatTextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minWidth = 48.dp,
        minHeight = 36.dp,
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        textStyle = NexioTheme.textStyles.button
    )
}

@Composable
internal fun AppTextField(value: String, onValueChange: (String) -> Unit, label: String) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        useLabelAsPlaceholder = true,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Align dialog actions in one row; callers can give them equal weight. */
@Composable
internal fun AppActionRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/** Use the library's morphing trigger and popup together, without custom positioning. */
@Composable
internal fun AppAccountManager(
    status: String,
    platforms: List<String>,
    selectedIndex: Int,
    onPlatformSelected: (Int) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        AppChoiceSelector("登录平台", platforms, selectedIndex, onPlatformSelected, status)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
internal fun AppChoiceSelector(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    summary: String? = null
) {
    OptionDropdownMenu(
        title = title,
        summary = summary,
        entry = DropdownEntry(items.mapIndexed { index, text ->
            DropdownItem(text = text, selected = index == selectedIndex, onClick = { onSelected(index) })
        }),
        enabled = items.size > 1,
        liquidGlassBackdrop = LocalPageBackdrop.current
    )
}

@Composable
internal fun AppDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissible: Boolean = true,
    useGlassBackdrop: Boolean = true,
    useNativeTouchWindow: Boolean = false,
    content: @Composable () -> Unit
) {
    if (useNativeTouchWindow) {
        Dialog(
            onDismissRequest = { if (dismissible) onDismissRequest() },
            properties = DialogProperties(
                dismissOnBackPress = dismissible,
                dismissOnClickOutside = dismissible,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = true
            )
        ) {
            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            val dimAmount = DialogDefaults.windowDimmingColor().alpha
            SideEffect {
                dialogWindow?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                dialogWindow?.let { window ->
                    window.attributes = window.attributes.apply { this.dimAmount = dimAmount }
                }
            }
            Box(
                modifier.fillMaxSize().padding(vertical = DialogDefaults.outsideMargin.height),
                contentAlignment = Alignment.BottomCenter
            ) {
                Card(
                    modifier = Modifier.padding(horizontal = DialogDefaults.outsideMargin.width)
                        .widthIn(max = DialogDefaults.MaxWidth).fillMaxWidth().fillMaxHeight(0.92f),
                    cornerRadius = DialogDefaults.CornerRadius,
                    colors = CardDefaults.defaultColors(color = DialogDefaults.backgroundColor()),
                    insideMargin = PaddingValues(
                        horizontal = DialogDefaults.insideMargin.width,
                        vertical = DialogDefaults.insideMargin.height
                    ),
                    content = { content() }
                )
            }
        }
        return
    }
    var visible by remember { mutableStateOf(true) }
    OverlayDialog(
        show = visible,
        modifier = modifier.fillMaxWidth(),
        liquidGlassBackdrop = if (useGlassBackdrop) LocalPageBackdrop.current else null,
        onDismissRequest = if (dismissible) ({ visible = false }) else null,
        onDismissFinished = onDismissRequest,
        content = content
    )
}

@Composable
internal fun AppTopBar(title: String, scrollBehavior: SharedScrollBehavior, onBack: (() -> Unit)? = null) {
    val material = rememberTopBarMaterialState(scrollBehavior)
    val alpha = material.alpha()
    Box {
        ProgressiveBlurTopBar(
            backdrop = LocalPageBackdrop.current,
            modifier = Modifier.matchParentSize(),
            height = 120.dp,
            blurAlpha = alpha,
            maskAlpha = { alpha }
        ) {}
        CollapsibleTopAppBar(
            title = title,
            scrollBehavior = scrollBehavior,
            materialState = material,
            showLargeTitle = onBack == null,
            startAction = if (onBack != null) ({ _, _ ->
                AppBackButton(onBack, NexioTheme.colorScheme.onSurface)
            }) else null,
            endAction = { _, _ ->
                if (onBack == null) Image(
                    painterResource(R.drawable.app_header_icon), null,
                    Modifier.size(36.dp).clip(CircleShape)
                )
            }
        )
    }
}

@Composable
internal fun AppBackButton(onClick: () -> Unit, tint: Color) {
    IconButton(
        onClick = onClick,
        backdrop = LocalPageBackdrop.current,
        modifier = Modifier.size(38.dp),
        icon = NexioIcons.ChevronBackward,
        contentDescription = "返回",
        shadowAlpha = 0f,
        iconTint = tint
    )
}

@Composable
internal fun AppCloseButton(onClick: () -> Unit, description: String = "关闭") {
    IconButton(
        onClick = onClick,
        backdrop = LocalPageBackdrop.current,
        modifier = Modifier.size(38.dp),
        icon = NexioIcons.Basic.Close,
        contentDescription = description,
        shadowAlpha = 0f
    )
}

@Composable
internal fun AppScrollToTopButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        backdrop = LocalPageBackdrop.current,
        contentDescription = "回到顶部",
        modifier = modifier.size(40.dp),
        buttonHeight = 40.dp,
        shadowAlpha = 0f
    ) {
        androidx.compose.material3.Icon(
            NexioIcons.ChevronBackward,
            contentDescription = null,
            modifier = Modifier.size(22.dp).rotate(90f),
            tint = NexioTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun AppResultSurface(standalone: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (standalone) Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp), content = content)
    else Column(Modifier.fillMaxWidth(), content = content)
}

@Composable
internal fun AppBottomBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val items = remember {
        listOf(
            BottomBarItem(NexioIcons.Home, "解析"),
            BottomBarItem(NexioIcons.FileDownloads, "已保存"),
            BottomBarItem(NexioIcons.ContactsCircle, "账号")
        )
    }
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp)) {
        BottomBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = LocalPageBackdrop.current,
            modifier = Modifier.fillMaxWidth(),
            height = 52.dp,
            tabWidthFraction = 1f / items.size
        )
    }
}
