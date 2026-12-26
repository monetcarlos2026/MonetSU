package com.monetcarlos.monetsu.manager

import android.graphics.drawable.GradientDrawable
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.RoundedRectangle
import com.monetcarlos.monetsu.manager.glass.LocalGlassHdr
import com.monetcarlos.monetsu.manager.glass.hdrOptionFill
import java.util.function.Consumer

internal const val DIALOG_DIM = .32f
internal val LocalDialogContent = staticCompositionLocalOf { false }
private val dialogRadius = 28.dp
internal val dialogShape = RoundedRectangle(dialogRadius)

@Composable
internal fun Modifier.dialogGlass(backdrop: Backdrop? = null, windowBlur: Boolean = false): Modifier {
    val dark = isSystemInDarkTheme()
    val tint = paper().copy(alpha = if (dark) .89f else .84f)
    val side = Color.White.copy(alpha = if (dark) .08f else .06f)
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) .52f else .96f),
        .18f to side,
        .82f to side,
        1f to Color.White.copy(alpha = if (dark) .45f else .86f),
    )
    val surface = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { dialogShape },
            effects = {
                vibrancy()
                blur(32.dp.toPx())
            },
            highlight = { null },
            // The outer rounded layer owns clipping; a separate backdrop shadow
            // can briefly expose its rectangular offscreen buffer while fading.
            shadow = { null },
            onDrawSurface = { drawRect(tint) },
        )
    } else {
        Modifier.background(if (windowBlur) tint else paper())
    }
    // Clip the backdrop, rim, HDR bitmap and descendants as one surface.
    // Clipping only the plain-background branch leaves the glass branch's
    // offscreen render target unmasked during the first animation frames.
    return clip(dialogShape).then(surface).border(1.dp, rim, dialogShape)
}

/** Native Dialogs keep their own window, focus handling and dismissal behavior. */
@Composable
internal fun GlassDialogPanel(
    modifier: Modifier = Modifier,
    dialogWindow: Window? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    val window = dialogWindow ?: (view.parent as? DialogWindowProvider)?.window
    val density = LocalDensity.current
    var blurEnabled by remember(window) { mutableStateOf(false) }
    DisposableEffect(window, density) {
        val manager = view.context.getSystemService(WindowManager::class.java)
        val original = window?.decorView?.background
        val originalDim = window?.attributes?.dimAmount
        val originalBlur = window?.attributes?.blurBehindRadius ?: 0
        val flags = WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        val addedFlags = flags and (window?.attributes?.flags ?: 0).inv()
        val listener = Consumer<Boolean> { enabled -> blurEnabled = enabled }
        if (window != null && manager != null) {
            window.addFlags(flags)
            window.attributes = window.attributes.apply {
                blurBehindRadius = with(density) { 16.dp.roundToPx() }.coerceAtMost(64)
            }
            window.setDimAmount(DIALOG_DIM)
            window.setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = with(density) { dialogRadius.toPx() }
                setColor(android.graphics.Color.TRANSPARENT)
            })
            window.setBackgroundBlurRadius(with(density) { 34.dp.roundToPx() }.coerceAtMost(120))
            blurEnabled = manager.isCrossWindowBlurEnabled
            manager.addCrossWindowBlurEnabledListener(listener)
        }
        onDispose {
            if (window != null && manager != null) {
                manager.removeCrossWindowBlurEnabledListener(listener)
                window.setBackgroundBlurRadius(0)
                window.setBackgroundDrawable(original)
                originalDim?.let(window::setDimAmount)
                window.clearFlags(addedFlags)
                window.attributes = window.attributes.apply { blurBehindRadius = originalBlur }
            }
        }
    }
    CompositionLocalProvider(LocalDialogContent provides true) {
        Column(modifier.fillMaxWidth().dialogGlass(windowBlur = blurEnabled).hdrOptionFill(LocalGlassHdr.current),
            content = content)
    }
}

/**
 * Reserve the title and action area before measuring scrollable content.
 * The non-filling weight keeps short dialogs compact and limits long bodies
 * to the remaining safe height, with no scrolling or edge fade over actions.
 */
@Composable
internal fun FixedDialogLayout(
    padding: Dp = 20.dp,
    spacing: Dp = 12.dp,
    header: @Composable ColumnScope.() -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing), content = header)
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .clipToBounds().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing), content = footer)
    }
}
