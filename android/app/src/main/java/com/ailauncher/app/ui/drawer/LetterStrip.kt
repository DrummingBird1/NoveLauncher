package com.ailauncher.app.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.drawer.LetterSection
import com.ailauncher.app.domain.drawer.letterAt
import com.ailauncher.app.domain.drawer.lettersPerLabel
import com.ailauncher.app.domain.drawer.sectionAt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

val LETTER_STRIP_WIDTH = 32.dp

/** A letter gets no more than this, so that a short strip stays low, where a thumb reaches it. */
private val TALLEST_LETTER = 22.dp
private val SHORTEST_LETTER = 14.dp
private val LETTER_SIZE = 11.dp
private val BUBBLE_SIZE = 72.dp
private val BUBBLE_GAP = 24.dp

/**
 * v20: the letters of the list along its end edge. Touching or dragging jumps to a letter and shows it
 * in a bubble beside the finger. For TalkBack it is one slider that steps from letter to letter.
 *
 * Lay it over the grid that [gridState] belongs to, whose apps come after [itemsBefore] other items.
 */
@Composable
fun LetterStrip(
    sections: List<LetterSection>,
    gridState: LazyGridState,
    itemsBefore: Int,
    haptic: Boolean,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var fingerY by remember { mutableStateOf<Float?>(null) }

    // The last letters may all be on screen at the end of the list, where it can't scroll any
    // further, so the letter that was picked counts for as long as the list stays where it went.
    var picked by remember(sections) { mutableIntStateOf(-1) }
    var pickedPlace by remember(sections) { mutableIntStateOf(-1) }
    val current by remember(sections, itemsBefore) {
        derivedStateOf {
            val place = gridState.firstVisibleItemIndex
            if (picked >= 0 && (fingerY != null || place == pickedPlace)) picked else sections.sectionAt(place - itemsBefore)
        }
    }

    fun pick(section: Int) {
        picked = section
        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            gridState.scrollToItem(sections[section].start + itemsBefore)
            pickedPlace = gridState.firstVisibleItemIndex
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val stripHeight = minOf(TALLEST_LETTER * sections.size, maxHeight)
        val label = stringResource(R.string.drawer_letters)
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .width(LETTER_STRIP_WIDTH)
                .height(stripHeight)
                // At the edge of the screen, where a thumb that starts inwards would be "back".
                .systemGestureExclusion()
                .clearAndSetSemantics {
                    testTag = "letter_strip"
                    traversalIndex = -1f
                    contentDescription = label
                    stateDescription = sections[current].letter
                    val last = sections.lastIndex
                    progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 0f..last.toFloat(), (last - 1).coerceAtLeast(0))
                    setProgress { target ->
                        // A step smaller than one letter still means the next one.
                        val by = target - current
                        val to = current + (by.roundToInt().takeIf { it != 0 } ?: by.sign.toInt())
                        (to != current && to in sections.indices).also { if (it) pick(to) }
                    }
                }.pointerInput(sections, itemsBefore, haptic) {
                    awaitEachGesture {
                        // Consumed from the first touch, or the pager and the list would take the drag.
                        val down = awaitFirstDown()
                        var touched = -1

                        fun touch(y: Float) {
                            fingerY = y
                            val section = letterAt(y, size.height.toFloat(), sections.size)
                            if (section != touched) pick(section)
                            touched = section
                        }
                        try {
                            down.consume()
                            touch(down.position.y)
                            drag(down.id) { change ->
                                change.consume()
                                touch(change.position.y)
                            }
                        } finally {
                            fingerY = null
                        }
                    }
                },
        ) {
            val perLabel = lettersPerLabel(sections.size, stripHeight.value, SHORTEST_LETTER.value)
            sections.indices.chunked(perLabel).forEach { group ->
                val isCurrent = current in group
                Box(Modifier.weight(group.size.toFloat()).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        sections[if (isCurrent) current else group.first()].letter,
                        // The strip has a fixed amount of room; the bubble is there to be read.
                        fontSize = LETTER_SIZE.asSp(),
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.wrapContentHeight(unbounded = true),
                    )
                }
            }
        }

        fingerY?.let { y ->
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val top = (maxHeight - stripHeight - BUBBLE_SIZE / 2).toPx() + y
                        IntOffset(
                            x = -(LETTER_STRIP_WIDTH + BUBBLE_GAP).roundToPx(),
                            y = top.coerceIn(0f, (maxHeight - BUBBLE_SIZE).toPx().coerceAtLeast(0f)).roundToInt(),
                        )
                    }.size(BUBBLE_SIZE)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .testTag("letter_bubble"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    sections[current].letter,
                    fontSize = (BUBBLE_SIZE / 2).asSp(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun Dp.asSp() = with(LocalDensity.current) { toSp() }
