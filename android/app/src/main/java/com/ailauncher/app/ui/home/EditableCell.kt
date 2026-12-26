package com.ailauncher.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.spanAfterDrag

private val REMOVE_CIRCLE = 26.dp
private val REMOVE_MAX = 48.dp
private const val REMOVE_SHARE = 0.45f
private val STACK_BUTTON = 32.dp
private val STACK_BUTTON_FROM = 96.dp
private val SMALL_STACK_BUTTON = 24.dp

/**
 * An item in edit mode: it can be dragged and removed, and widgets and blocks have a resize
 * handle. A cover keeps touches off the content, so nothing launches while arranging.
 *
 * It wraps the content outside edit mode too: moving a widget's view to a new parent on
 * every mode change would build it again, and it comes back blank.
 */
@Composable
fun EditableCell(
    editing: Boolean,
    item: HomeItem,
    drag: HomeDrag,
    columns: Int,
    rows: Int,
    onRemove: () -> Unit,
    // The gesture is the same for every size on the way of one drag.
    onResize: (spanX: Int, spanY: Int, gesture: Any?) -> Unit,
    label: String,
    onNudge: (dx: Int, dy: Int) -> Unit,
    // To the grid pages beside this one, null where there is none.
    onPreviousPage: (() -> Unit)? = null,
    onNextPage: (() -> Unit)? = null,
    // From a page to the dock, and from the dock to the page on screen.
    onToDock: (() -> Unit)? = null,
    onFromDock: (() -> Unit)? = null,
    // Whether what is dragged over this would join it, in a folder or a stack.
    joinTarget: Boolean = false,
    // Opens the list of what is in this place. Null where only one thing can be.
    onStack: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val latestItem by rememberUpdatedState(item)
    val latestResize by rememberUpdatedState(onResize)
    val openStack by rememberUpdatedState(onStack?.takeIf { item.stacked.isNotEmpty() })
    var size by remember { mutableStateOf(IntSize.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val resizable = item.content is HomeContent.Widget || item.content is HomeContent.Block
    // Leaving mid-drag (edit mode closed, app uninstalled) cancels nothing by itself.
    val cell = remember { Any() }
    DisposableEffect(item.id, editing) { onDispose { drag.cancel(cell) } }
    val dragged by remember(drag, item.id) { derivedStateOf { drag.id == item.id } }
    if (dragged && drag.isHeldBy(cell)) KeepPage()
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .onPlaced { place[0] = it }
            .then(
                if (editing) {
                    Modifier.pointerInput(item.id) {
                        detectDragGestures(
                            onDragStart = { place[0]?.let { drag.start(item.id, cell, it.positionInRoot(), it.size) } },
                            onDrag = { change, amount ->
                                change.consume()
                                place[0]?.let { drag.move(cell, amount, finger = it.localToRoot(change.position)) }
                            },
                            onDragEnd = { drag.drop(cell) },
                            onDragCancel = { drag.cancel(cell) },
                        )
                    }
                } else {
                    Modifier
                },
            ).drawWithContent {
                // While it is dragged, DraggedItem draws it, over all the pages.
                if (dragged) drag.picture.record { this@drawWithContent.drawContent() } else drawContent()
            },
        contentAlignment = Alignment.Center,
    ) {
        // Arranging, a screen reader meets the item once, with its actions; the content's
        // own click would launch it straight through the cover.
        Box(
            Modifier.matchParentSize().then(if (editing) Modifier.clearAndSetSemantics {} else Modifier),
            contentAlignment = Alignment.Center,
            content = content,
        )
        if (!editing) return@Box
        val actions =
            editActions(
                item,
                resizable,
                rtl,
                onRemove,
                onNudge,
                onPreviousPage,
                onNextPage,
                onToDock,
                onFromDock,
                onStack,
            ) { spanX, spanY -> onResize(spanX, spanY, null) }
        Box(
            Modifier
                .matchParentSize()
                .padding(2.dp)
                // A thick, filled outline says "let go and it joins this one".
                .border(
                    if (joinTarget) 3.dp else 1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = if (joinTarget) 1f else 0.6f),
                    RoundedCornerShape(14.dp),
                ).background(
                    MaterialTheme.colorScheme.primary.copy(alpha = if (joinTarget) 0.25f else 0f),
                    RoundedCornerShape(14.dp),
                ).semantics {
                    contentDescription = label
                    customActions = actions
                }
                // Swallows taps on their way to the content below. One on a stack opens its list.
                .pointerInput(Unit) { detectTapGestures { openStack?.invoke() } },
        )
        val remove = if (label.isEmpty()) stringResource(R.string.action_remove) else stringResource(R.string.action_remove_item, label)
        // v20: the circle is small so the item stays in view, with room around it to hit it. That room
        // ends before the middle of the item, which is where people touch it to drag it.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .sizeIn(REMOVE_CIRCLE, REMOVE_CIRCLE, REMOVE_MAX / REMOVE_SHARE, REMOVE_MAX / REMOVE_SHARE)
                .fillMaxSize(REMOVE_SHARE)
                .clip(RoundedCornerShape(13.dp))
                .clickable(onClick = onRemove)
                .semantics { contentDescription = remove },
        ) {
            Box(
                Modifier.size(REMOVE_CIRCLE).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        // A small item has no room for a third button and can be dragged onto another to stack them. But
        // what is in a stack comes out again only through its list, so a stack always has one.
        val roomy = with(LocalDensity.current) { minOf(size.width, size.height) >= STACK_BUTTON_FROM.roundToPx() }
        if (onStack != null && (roomy || item.stacked.isNotEmpty())) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .size(if (roomy) STACK_BUTTON else SMALL_STACK_BUTTON)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onStack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Layers,
                    stringResource(R.string.action_stack),
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        if (resizable) {
            val resize = stringResource(R.string.action_resize)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(32.dp)
                    // The handle often sits at the screen's edge, where a drag would be "back".
                    .systemGestureExclusion()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .pointerInput(item.id, columns, rows, rtl) {
                        var total = Offset.Zero
                        var startX = 1
                        var startY = 1
                        var cellWidth = 1f
                        var cellHeight = 1f
                        var asked = 1 to 1
                        var gesture = Any()
                        detectDragGestures(
                            onDragStart = {
                                total = Offset.Zero
                                startX = latestItem.spanX
                                startY = latestItem.spanY
                                cellWidth = size.width / startX.toFloat()
                                cellHeight = size.height / startY.toFloat()
                                asked = startX to startY
                                gesture = Any()
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                total += amount
                                // The handle is at the end side, so right-to-left grows leftwards.
                                val next =
                                    spanAfterDrag(startX, if (rtl) -total.x else total.x, cellWidth, columns) to
                                        spanAfterDrag(startY, total.y, cellHeight, rows)
                                if (next != asked) {
                                    asked = next
                                    latestResize(next.first, next.second, gesture)
                                }
                            },
                        )
                    }.semantics { contentDescription = resize },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.OpenInFull, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

/** Keeps the pager's page this is on while its item is dragged to another one: the cell has the gesture. */
@Composable
private fun KeepPage() {
    val page = LocalPinnableContainer.current
    DisposableEffect(page) {
        val pin = page?.pin()
        onDispose { pin?.release() }
    }
}

/** What a screen reader offers instead of dragging. Left and right are the screen's. */
@Composable
private fun editActions(
    item: HomeItem,
    resizable: Boolean,
    rtl: Boolean,
    onRemove: () -> Unit,
    onNudge: (dx: Int, dy: Int) -> Unit,
    onPreviousPage: (() -> Unit)?,
    onNextPage: (() -> Unit)?,
    onToDock: (() -> Unit)?,
    onFromDock: (() -> Unit)?,
    onStack: (() -> Unit)?,
    onResize: (spanX: Int, spanY: Int) -> Unit,
): List<CustomAccessibilityAction> {
    fun action(
        name: String,
        run: () -> Unit,
    ) = CustomAccessibilityAction(name) {
        run()
        true
    }
    val toStart = if (rtl) 1 else -1
    val moves =
        listOfNotNull(
            action(stringResource(R.string.action_nudge_up)) { onNudge(0, -1) },
            action(stringResource(R.string.action_nudge_down)) { onNudge(0, 1) },
            action(stringResource(R.string.action_nudge_left)) { onNudge(toStart, 0) },
            action(stringResource(R.string.action_nudge_right)) { onNudge(-toStart, 0) },
            onPreviousPage?.let { action(stringResource(R.string.action_previous_page), it) },
            onNextPage?.let { action(stringResource(R.string.action_next_page), it) },
            onToDock?.let { action(stringResource(R.string.action_to_dock), it) },
            onFromDock?.let { action(stringResource(R.string.action_from_dock), it) },
            onStack?.let { action(stringResource(R.string.action_stack), it) },
            action(stringResource(R.string.action_remove), onRemove),
        )
    if (!resizable) return moves
    return moves +
        listOf(
            action(stringResource(R.string.action_wider)) { onResize(item.spanX + 1, item.spanY) },
            action(stringResource(R.string.action_narrower)) { onResize(item.spanX - 1, item.spanY) },
            action(stringResource(R.string.action_taller)) { onResize(item.spanX, item.spanY + 1) },
            action(stringResource(R.string.action_shorter)) { onResize(item.spanX, item.spanY - 1) },
        )
}

/** Stands in, while editing, for an app or folder that can't be shown right now, so it can be removed. */
@Composable
fun MissingItem() {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.QuestionMark, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
