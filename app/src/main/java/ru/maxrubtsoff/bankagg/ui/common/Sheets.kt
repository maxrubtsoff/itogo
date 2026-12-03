package ru.maxrubtsoff.bankagg.ui.common

import android.os.Build
import android.view.View
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.maxrubtsoff.bankagg.domain.model.TourTarget
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The one bottom sheet (U-28): every sheet in the app rises, settles and goes
 * the same way — same veil, shape, handle and motion. Content scrolls above the
 * keyboard; [scroll] = false for a sheet that scrolls a list of its own.
 * The veil reaches the very bottom of the screen, under the gesture bar (B-40).
 * [imeField] — the sheet opens on a field with the keyboard (B-58): the room for
 * the keyboard is held from the first frame and the sheet rises in one move
 * alongside it, so the field never catches up with the keyboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlitokSheet(onDismiss: () -> Unit, scroll: Boolean = true, imeField: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // A tour plays inside one window, where its veil and light reach the sheet too (U-54).
    val inline = LocalInlineSheets.current
    if (inline != null) {
        InlineSheet(inline, scroll, content)
        return
    }
    if (imeField) {
        // A sheet with the keyboard always scrolls: a tall form must not push its title under the status bar (B-62).
        ImeSheet(onDismiss, scroll = true, content)
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Slitok.PanelTop,
        scrimColor = Slitok.Scrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        ClearSystemBars()
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
        Spacer(Modifier.height(12.dp))
    }
}

/** The height of the navigation (gesture) bar as the host activity's window sees it; 0 when unknown. */
@Composable
private fun activityNavigationBarPx(): Int {
    var ctx = LocalContext.current
    while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
    val decor = (ctx as? android.app.Activity)?.window?.decorView ?: return 0
    val insets = androidx.core.view.ViewCompat.getRootWindowInsets(decor) ?: return 0
    return insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
}

/** The keyboard's height the last time a sheet had one; 0 until the first one, when a usual numeric keyboard stands in. */
private var lastImePx = 0
private val DefaultIme = 280.dp

/** The height of the room under a sheet's content, as plain numbers (B-58, B-110). */
internal object ImeRoom {
    fun height(held: Int, now: Int, bars: Int, leaving: Boolean, released: Boolean): Int =
        maxOf(if (leaving || released) 0 else held, now, bars)
}

/** What one sheet has seen of the keyboard: how tall it got, and whether it has started to go. */
private class ImeSeen {
    var peak = 0
    var leaving = false
    var released by mutableStateOf(false)

    fun commit() {
        if (peak > 0) lastImePx = peak
    }
}

/**
 * Room for the keyboard under a sheet's content (B-58): the height the keyboard
 * had the last time, held from the first frame instead of growing with it, and
 * never less than the gesture bar. If the keyboard turns out taller, it grows to
 * fit. Once the keyboard starts to go, the room goes with it — no empty tail.
 */
@Composable
private fun ImeReserve() {
    val ime = WindowInsets.ime
    val bars = WindowInsets.navigationBars
    val fallback = with(LocalDensity.current) { DefaultIme.roundToPx() }
    // The dialog's own window may report no navigation bar (a sheet with a tall form ended under the
    // gesture bar, F-64): the activity under it knows it, and the room is never less than that.
    val activityBars = activityNavigationBarPx()
    val seen = remember { ImeSeen() }
    DisposableEffect(seen) { onDispose { seen.commit() } }
    // The keyboard never came (the fields don't take focus): let the room go (B-110).
    LaunchedEffect(seen) {
        delay(Motion.NORMAL + 300L)
        if (seen.peak == 0) seen.released = true
    }
    Spacer(
        Modifier.layout { measurable, constraints ->
            val now = ime.getBottom(this)
            if (now > seen.peak) seen.peak = now
            if (seen.peak > 0 && now < seen.peak) {
                seen.leaving = true
                seen.commit()
            }
            val held = if (lastImePx > 0) lastImePx else fallback
            val height = ImeRoom.height(held, now, maxOf(bars.getBottom(this), activityBars), seen.leaving, seen.released)
            val placeable = measurable.measure(constraints)
            layout(placeable.width, height) {}
        }
    )
}

/**
 * The sheet of a field with the keyboard (B-58): same veil, shape and handle as
 * [SlitokSheet], but it rises in one move on the motion scale (no spring) with the
 * keyboard's room already in it, and the field takes focus at once. It goes as a
 * [SlitokSheet] does: down with a finger on it or by the veil. With
 * «Remove animations» on it is simply there.
 */
@Composable
private fun ImeSheet(onDismiss: () -> Unit, scroll: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var leaving by remember { mutableStateOf(false) }
    val close = {
        if (!leaving) {
            leaving = true
            scope.launch {
                progress.animateTo(0f, Motion.tween(Motion.FAST, Motion.Standard))
                onDismiss()
            }
        }
        Unit
    }
    val latestClose by rememberUpdatedState(close)
    val flingPx = with(LocalDensity.current) { FlingDismiss.toPx() }
    // The status bar's height comes from the activity's window: inside the dialog it can arrive as 0 (B-76).
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(density).toDp() } + 8.dp
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ClearSystemBars(dim = 0f, imeInRoom = true)
        LaunchedEffect(Unit) { progress.animateTo(1f, Motion.tween(Motion.NORMAL)) }
        val none = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Slitok.Scrim, alpha = progress.value) }
                .clickable(interactionSource = none, indication = null) { close() }
                .padding(top = topInset),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = (1f - progress.value) * size.height }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Slitok.PanelTop)
                    // Down with a finger: the panel follows it; past a third of its height
                    // or with a flick it goes, otherwise it settles back.
                    .pointerInput(flingPx) {
                        val tracker = VelocityTracker()
                        var pulled = 0f
                        var level = 1f
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking(); pulled = 0f; level = progress.value },
                            onVerticalDrag = { change, dy ->
                                if (leaving || size.height == 0) return@detectVerticalDragGestures
                                pulled += dy
                                tracker.addPosition(change.uptimeMillis, Offset(0f, pulled))
                                level = (level - dy / size.height).coerceIn(0f, 1f)
                                val target = level
                                scope.launch { progress.snapTo(target) }
                            },
                            onDragEnd = {
                                val v = tracker.calculateVelocity().y
                                if (v > flingPx || (v > -flingPx && level < 1f - DragDismissShare)) latestClose()
                                else scope.launch { progress.animateTo(1f, Motion.tween(Motion.FAST)) }
                            },
                            onDragCancel = { scope.launch { progress.animateTo(1f, Motion.tween(Motion.FAST)) } }
                        )
                    }
                    .clickable(interactionSource = none, indication = null) {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.padding(vertical = 12.dp).size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Slitok.Faint))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = content
                )
                ImeReserve()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** The share of the panel pulled down after which letting go closes it. */
private const val DragDismissShare = 1f / 3f

/** A flick down faster than this closes the panel however far it got. */
private val FlingDismiss = 700.dp

/**
 * Where a tour draws the sheets of the screens it plays on (U-54): a real sheet
 * is a window of its own, above the tour's veil, so in a tour it is drawn in
 * place — the same content, the same look, in the one window the tour lights.
 */
class InlineSheetHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
}

/** Set only by a tour; null in the app, where sheets are real windows. */
val LocalInlineSheets = compositionLocalOf<InlineSheetHost?> { null }

@Composable
private fun InlineSheet(host: InlineSheetHost, scroll: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val latest by rememberUpdatedState(content)
    DisposableEffect(host) {
        host.content = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) { latest() }
        }
        onDispose { host.content = null }
    }
}

/**
 * The tour's sheet host: the sheet rises from the bottom of the screen and goes back down.
 * [bottomInset] is what the app's bottom bar (with the system bar) takes, so the sheet stands above it (B-112).
 */
@Composable
fun InlineSheetLayer(host: InlineSheetHost, modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val shown = host.content
    var last by remember { mutableStateOf(shown) }
    SideEffect { if (shown != null) last = shown }
    Box(modifier.fillMaxSize().padding(bottom = bottomInset), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = shown != null,
            enter = slideInVertically(Motion.tween(Motion.NORMAL)) { it } + fadeIn(Motion.tween(Motion.NORMAL)),
            exit = slideOutVertically(Motion.tween(Motion.FAST)) { it } + fadeOut(Motion.tween(Motion.FAST))
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .tourTarget(TourTarget.ADD_SHEET, radius = 28.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Slitok.PanelTop),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.padding(vertical = 12.dp).size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Slitok.Faint))
                (shown ?: last)?.invoke()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/**
 * A confirmation of something that can't be undone (U-40/A3): a «Слиток» panel
 * over the veil, a title, one line of what happens, two buttons.
 */
@Composable
fun SlitokDialog(
    title: String,
    onDismiss: () -> Unit,
    text: String? = null,
    content: (@Composable () -> Unit)? = null,
    buttons: (@Composable () -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ClearSystemBars(dim = 0.74f)
        Panel(Modifier.fillMaxWidth().padding(horizontal = 20.dp), radius = 20.dp) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title.nbsp(), style = MaterialTheme.typography.titleLarge, color = Slitok.Fg)
                if (text != null) Text(text.nbsp(), style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted)
                content?.invoke()
                if (buttons != null) {
                    Spacer(Modifier.height(4.dp))
                    ButtonRow { buttons() }
                }
            }
        }
    }
}

/** A date in a sheet (U-40/A4), in the palette, with «Готово». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlitokDatePicker(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, latest: LocalDate? = null) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.toEpochDay()?.times(86_400_000L),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                latest == null || utcTimeMillis <= latest.toEpochDay() * 86_400_000L
        }
    )
    SlitokSheet(onDismiss) {
        DatePicker(
            state = state,
            title = null,
            headline = null,
            showModeToggle = false,
            colors = DatePickerDefaults.colors(
                containerColor = Slitok.PanelTop,
                titleContentColor = Slitok.Muted,
                headlineContentColor = Slitok.Fg,
                weekdayContentColor = Slitok.Muted,
                subheadContentColor = Slitok.Muted,
                navigationContentColor = Slitok.Fg,
                yearContentColor = Slitok.Fg,
                currentYearContentColor = Slitok.Brass2,
                selectedYearContentColor = Slitok.OnBrassInk,
                selectedYearContainerColor = Slitok.Brass,
                dayContentColor = Slitok.Fg,
                selectedDayContentColor = Slitok.OnBrassInk,
                selectedDayContainerColor = Slitok.Brass,
                todayContentColor = Slitok.Brass2,
                todayDateBorderColor = Slitok.BrassLine,
                dividerColor = Slitok.Line
            )
        )
        BrassButton(
            onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.selectedDateMillis != null
        ) { Text("Готово") }
    }
}

/**
 * A sheet or dialog lives in its own window; Android paints a light strip over
 * the gesture bar there unless told not to (B-40). The veil then covers it too.
 */
@Composable
private fun ClearSystemBars(dim: Float? = null, imeInRoom: Boolean = false) {
    val view = LocalView.current
    SideEffect {
        val window = view.dialogWindow() ?: return@SideEffect
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        if (dim != null) window.setDimAmount(dim)
        // The room for the keyboard is already in the sheet; the window must not resize on top of it.
        if (imeInRoom && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
    }
}

private fun View.dialogWindow(): Window? {
    var v: Any? = this
    while (v != null) {
        if (v is DialogWindowProvider) return v.window
        v = (v as? View)?.parent
    }
    return null
}
