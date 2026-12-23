package com.venomai.free.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.abs

/**
 * Smooth iOS / Samsung Clock-style 3D vertical scroll wheel picker with magnetic snap
 * and crisp tactile haptic tick on every centered item change.
 */
@Composable
fun VenomScrollWheelPicker(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 74.dp,
    itemHeight: Dp = 46.dp,
    accentColor: Color = Color(0xFF06B6D4)
) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val safeInitial = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    var lastHapticIndex by remember { mutableIntStateOf(safeInitial) }

    val centeredIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) safeInitial
            else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }?.index
                    ?.coerceIn(0, items.lastIndex) ?: safeInitial
            }
        }
    }

    LaunchedEffect(centeredIndex) {
        if (centeredIndex != lastHapticIndex) {
            lastHapticIndex = centeredIndex
            VenomAlarmScheduler.triggerHapticTick(context)
            onSelectedIndexChanged(centeredIndex)
        }
    }

    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.coerceIn(0, items.lastIndex)
        if (!listState.isScrollInProgress && centeredIndex != target) {
            lastHapticIndex = target
            listState.scrollToItem(target)
        }
    }

    Box(
        modifier = modifier
            .width(width)
            .height(itemHeight * 3),
        contentAlignment = Alignment.Center
    ) {
        // Highlighted center selection band
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        )

        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items.size) { idx ->
                val distance = abs(idx - centeredIndex)
                val scale = when (distance) {
                    0 -> 1.0f
                    1 -> 0.78f
                    else -> 0.65f
                }
                val alpha = when (distance) {
                    0 -> 1.0f
                    1 -> 0.45f
                    else -> 0.22f
                }
                Box(
                    modifier = Modifier
                        .height(itemHeight)
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items[idx],
                        fontSize = if (distance == 0) 28.sp else 22.sp,
                        fontWeight = if (distance == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (distance == 0) VenomColors.TextPrimary else VenomColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
