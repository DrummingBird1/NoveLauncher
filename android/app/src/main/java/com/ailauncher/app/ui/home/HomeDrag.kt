package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.DrawnGrid
import com.ailauncher.app.domain.home.edgeStep
import com.ailauncher.app.domain.home.nextGridPage
import com.ailauncher.app.ui.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How near the side of the screen a finger moves the pages. Narrow, so the outer column stays free to drop on. */
private val PAGING_EDGE = 24.dp
private const val PAGING_DELAY_MS = 600L

/**
 * The item being dragged in edit mode. v20: it belongs to the launcher and not to a page, since
 * an item can be taken from one page to another.
 *
 * The cell the finger took it from stays where it was, on a page kept alive or in the dock, and
 * has the gesture and a widget's view.
 * [DraggedItem] draws the [picture] of it over the pages. That goes on after the finger lifts,
 * until the page shows the layout with the item in its new place.
 */
class HomeDrag(
    internal val picture: GraphicsLayer,
    /** The page on screen; null while the pages move. */
    internal val pageOnScreen: () -> String?,
) {
    private enum class Phase { NONE, HELD, DROPPED, TAKEN, STORED }

    private var phase by mutableStateOf(Phase.NONE)

    var id by mutableStateOf<Long?>(null)
        private set
    private var cell by mutableStateOf<Any?>(null)
    private var start = Offset.Zero
    private var moved by mutableStateOf(Offset.Zero)

    /** Null once it is off the screen. */
    internal var finger by mutableStateOf<Offset?>(null)
        private set

    /** The cells of the grid pages and of the dock's pages, by zone. */
    internal val grids = mutableStateMapOf<String, LayoutCoordinates>()

    /** The dock over the pages, and which page of it shows. */
    internal var dock by mutableStateOf<DockPages?>(null)

    /** Null while there is no dock. */
    internal val dockGrid: LayoutCoordinates? get() = dock?.let { grids[it.onScreen] }?.takeIf { it.isAttached }

    /** Whether it would be the dock that takes the item, and the dock has more pages than one to turn. */
    internal val isOverDockPages: Boolean
        get() {
            val top = dockGrid?.positionInRoot()?.y ?: return false
            return (dock?.zones?.size ?: 0) > 1 && topLeft.y + size.height / 2f >= top
        }

    var size = IntSize.Zero
        private set

    /** The item's top-left corner, in the root's coordinates like everything here. */
    val topLeft: Offset get() = start + moved

    internal val isDropped: Boolean get() = phase == Phase.DROPPED

    internal val isStored: Boolean get() = phase == Phase.STORED

    fun isHeldBy(cell: Any): Boolean = this.cell === cell

    /** Whether the item is over [pageId], and that page and the dock are at rest. */
    fun isOver(pageId: String): Boolean = id != null && pageOnScreen() == pageId && dock?.pager?.isScrollInProgress != true

    internal fun isDroppedOn(pageId: String): Boolean = isDropped && isOver(pageId)

    /** One drag at a time: a second finger on another item is ignored. */
    fun start(
        itemId: Long,
        cell: Any,
        topLeft: Offset,
        size: IntSize,
    ) {
        if (id != null) return
        id = itemId
        this.cell = cell
        start = topLeft
        moved = Offset.Zero
        this.size = size
        phase = Phase.HELD
    }

    fun move(
        cell: Any,
        amount: Offset,
        finger: Offset,
    ) {
        if (!isHeldBy(cell) || phase != Phase.HELD) return
        moved += amount
        this.finger = finger
    }

    /** The finger lifted. The page under the item takes it from here, see [TakeDrops]. */
    fun drop(cell: Any) {
        if (!isHeldBy(cell) || phase != Phase.HELD) return
        finger = null
        phase = Phase.DROPPED
    }

    /** The gesture was cut short or the cell is gone. An item a page has taken is not called back. */
    fun cancel(cell: Any) {
        if (isHeldBy(cell) && phase != Phase.TAKEN && phase != Phase.STORED) clear()
    }

    internal fun take(): Long? {
        if (phase != Phase.DROPPED) return null
        phase = Phase.TAKEN
        return id
    }

    /** The drop is stored, or was refused, and the page has the layout to show. */
    internal fun stored() {
        if (phase == Phase.TAKEN) phase = Phase.STORED
    }

    internal fun clear() {
        id = null
        cell = null
        finger = null
        phase = Phase.NONE
    }
}

/** [pages] are the ids of the pager's pages. */
@Composable
fun rememberHomeDrag(
    pager: PagerState,
    pages: List<String>,
): HomeDrag {
    val picture = rememberGraphicsLayer().apply { alpha = 0.85f }
    val latestPages by rememberUpdatedState(pages)
    return remember(picture, pager) {
        HomeDrag(picture) { if (pager.isScrollInProgress) null else latestPages.getOrNull(pager.currentPage) }
    }
}

/**
 * Lets a grid page take the item that is dropped while it is on screen, at rest. [onDrop] calls
 * back once the page has the layout to show, also when there was no room.
 */
@Composable
fun TakeDrops(
    drag: HomeDrag,
    pageId: String,
    onDrop: (id: Long, onStored: () -> Unit) -> Unit,
) {
    val latestDrop by rememberUpdatedState(onDrop)
    val dropped = drag.isDroppedOn(pageId)
    LaunchedEffect(dropped) {
        if (dropped) drag.take()?.let { latestDrop(it, drag::stored) }
    }
}

/**
 * Draws the dragged item over the pages, and moves to the next grid page while it is held at
 * a side of the screen, or over the dock to the dock's next page. [grids] says which of the pager's pages are grids.
 */
@Composable
fun DraggedItem(
    drag: HomeDrag,
    pager: PagerState,
    grids: List<Boolean>,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                origin = it.positionInRoot()
                width = it.size.width.toFloat()
            }.drawBehind {
                if (drag.id == null) return@drawBehind
                val at = drag.topLeft - origin
                translate(at.x, at.y) { drawLayer(drag.picture) }
            },
    )

    val stored = drag.isStored
    LaunchedEffect(stored) {
        if (!stored) return@LaunchedEffect
        // The new layout is composed in the frame this waits for, so the item is never seen in its old cell.
        withFrameNanos {}
        drag.clear()
    }

    // A second finger can turn to a page that isn't a grid, where nothing takes the item.
    val nowhere = drag.isDropped && !pager.isScrollInProgress && grids.getOrNull(pager.currentPage) != true
    LaunchedEffect(nowhere) { if (nowhere) drag.clear() }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = with(LocalDensity.current) { PAGING_EDGE.toPx() }
    val step by remember(drag, rtl, edge) {
        derivedStateOf { drag.finger?.let { edgeStep(it.x - origin.x, width, edge, rtl) } ?: 0 }
    }
    val latestGrids by rememberUpdatedState(grids)
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val overDock by remember(drag) { derivedStateOf { drag.isOverDockPages } }
    LaunchedEffect(step, overDock) {
        while (step != 0) {
            delay(PAGING_DELAY_MS)
            val turning = drag.dock?.pager?.takeIf { overDock } ?: pager
            val next =
                if (overDock) {
                    (turning.currentPage + step).takeIf { it in 0 until turning.pageCount }
                } else {
                    nextGridPage(latestGrids, pager.currentPage, step)
                } ?: break
            // Not part of this effect: a finger that leaves the side would stop the pages halfway.
            scope.launch { if (reduceMotion) turning.scrollToPage(next) else turning.animateScrollToPage(next) }.join()
        }
    }
}

/** This grid's place on screen, for [com.ailauncher.app.domain.home.landing]. */
fun LayoutCoordinates.drawn(rows: Int): DrawnGrid {
    val at = positionInRoot()
    return DrawnGrid(at.x, at.y, size.width.toFloat(), size.height.toFloat(), rows)
}
