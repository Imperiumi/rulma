package fi.sakky.wilmafast.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

enum class RulmaTab(
    val baseLabel: String,
    val icon: ImageVector
) {
    Schedule("Schedule", Icons.Rounded.CalendarMonth),
    Messages("Messages", Icons.Rounded.Mail),
    Exams("Exams", Icons.AutoMirrored.Rounded.Assignment)
}

@Composable
fun RulmaMainPagerScreen(
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
    messagesCount: Int,
    examsCount: Int,
    scheduleContent: @Composable () -> Unit,
    messagesContent: @Composable () -> Unit,
    examsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = RulmaTab.entries
    val pagerState = rememberPagerState(
        initialPage = selectedTab.coerceIn(0, tabs.lastIndex),
        pageCount = { tabs.size }
    )

    // Only the "outside" tab changes (bottom bar taps) need to drive the pager.
    LaunchedEffect(selectedTab) {
        val clamped = selectedTab.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != clamped) {
            pagerState.animateScrollToPage(clamped)
        }
    }

    // Report the page once a swipe has settled instead of while the fling is
    // still running. Updating `selectedTab` mid-fling recomposes the whole
    // scaffold (top bar, pager, all tab content), which is what caused the jank.
    val latestSelectedTab by rememberUpdatedState(selectedTab)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != latestSelectedTab) {
                onSelectedTabChange(page)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // Keep all three tabs composed so a swipe never has to inflate a
            // whole page (LazyColumn included) in the middle of the gesture.
            beyondViewportPageCount = tabs.size - 1,
            key = { tabs[it] }
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 96.dp)
            ) {
                when (tabs[page]) {
                    RulmaTab.Schedule -> scheduleContent()
                    RulmaTab.Messages -> messagesContent()
                    RulmaTab.Exams -> examsContent()
                }
            }
        }

        FloatingCutoutBottomBar(
            tabs = tabs,
            pagerState = pagerState,
            messagesCount = messagesCount,
            examsCount = examsCount,
            onSelectTab = { index -> onSelectedTabChange(index) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun FloatingCutoutBottomBar(
    tabs: List<RulmaTab>,
    pagerState: PagerState,
    messagesCount: Int,
    examsCount: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val barHeight: Dp = 64.dp
    val bubbleSize: Dp = 54.dp
    val cutoutRadius: Dp = 33.dp
    val barColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest
    val barOutline: Color = MaterialTheme.colorScheme.outlineVariant
    val activeBubbleColor: Color = MaterialTheme.colorScheme.primary
    val activeIconColor: Color = MaterialTheme.colorScheme.onPrimary
    val inactiveIconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant

    val density = LocalDensity.current

    // Reading currentPage here is fine: it flips only when a page boundary is
    // crossed, not on every frame of the drag.
    val activePage = pagerState.currentPage

    fun labelFor(tab: RulmaTab): String = when (tab) {
        RulmaTab.Schedule -> "Schedule"
        RulmaTab.Messages -> "Messages ($messagesCount)"
        RulmaTab.Exams -> "Exams ($examsCount)"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight + 22.dp)
    ) {
        val tabWidth = maxWidth / tabs.size
        val cutoutRadiusPx = with(density) { cutoutRadius.toPx() }
        val barTopOffsetPx = with(density) { 22.dp.toPx() }
        val barHeightPx = with(density) { barHeight.toPx() }
        val cornerRadiusPx = with(density) { 24.dp.toPx() }
        val bubbleSizePx = with(density) { bubbleSize.toPx() }
        val bubbleTopPx = with(density) { 4.dp.toPx() }
        // Reused across frames to avoid allocating a new Path on every swipe frame.
        val barPath = remember { Path() }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight + 22.dp)
        ) {
            // Read the pager offset in the draw phase: it invalidates only this
            // Canvas each frame, instead of recomposing the screen and bar.
            val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, (tabs.size - 1).toFloat())
            val centerX = (tabWidth * (progress + 0.5f)).toPx()

            val left = 0f
            val right = size.width
            val top = barTopOffsetPx
            val bottom = barTopOffsetPx + barHeightPx

            val cutoutStart = (centerX - cutoutRadiusPx * 1.35f).coerceAtLeast(left + cornerRadiusPx)
            val cutoutEnd = (centerX + cutoutRadiusPx * 1.35f).coerceAtMost(right - cornerRadiusPx)

            val path = barPath.apply {
                reset()
                moveTo(left, bottom - cornerRadiusPx)
                arcTo(
                    rect = Rect(left, bottom - cornerRadiusPx * 2f, left + cornerRadiusPx * 2f, bottom),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(right - cornerRadiusPx, bottom)
                arcTo(
                    rect = Rect(right - cornerRadiusPx * 2f, bottom - cornerRadiusPx * 2f, right, bottom),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(right, top + cornerRadiusPx)
                arcTo(
                    rect = Rect(right - cornerRadiusPx * 2f, top, right, top + cornerRadiusPx * 2f),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(cutoutEnd, top)
                cubicTo(
                    x1 = centerX + cutoutRadiusPx * 0.85f,
                    y1 = top,
                    x2 = centerX + cutoutRadiusPx * 0.9f,
                    y2 = top + cutoutRadiusPx * 0.95f,
                    x3 = centerX,
                    y3 = top + cutoutRadiusPx * 0.95f
                )
                cubicTo(
                    x1 = centerX - cutoutRadiusPx * 0.9f,
                    y1 = top + cutoutRadiusPx * 0.95f,
                    x2 = centerX - cutoutRadiusPx * 0.85f,
                    y2 = top,
                    x3 = cutoutStart,
                    y3 = top
                )
                lineTo(left + cornerRadiusPx, top)
                arcTo(
                    rect = Rect(left, top, left + cornerRadiusPx * 2f, top + cornerRadiusPx * 2f),
                    startAngleDegrees = 270f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                close()
            }

            drawPath(
                path = path,
                color = barColor
            )
            drawPath(
                path = path,
                color = barOutline,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(barHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == activePage
                val iconLift by animateDpAsState(
                    targetValue = if (isSelected) (-4).dp else 0.dp,
                    animationSpec = spring(stiffness = 500f, dampingRatio = 0.75f),
                    label = "tab_icon_lift"
                )
                val tabLabel = labelFor(tab)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.offset(y = iconLift)
                    ) {
                        if (!isSelected) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tabLabel,
                                tint = inactiveIconColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tabLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = inactiveIconColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                // Read the pager offset in the layout phase so following the
                // finger only re-lays out the bubble, without recomposition.
                .offset {
                    val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .coerceIn(0f, (tabs.size - 1).toFloat())
                    val centerX = (tabWidth * (progress + 0.5f)).toPx()
                    IntOffset(
                        x = (centerX - bubbleSizePx / 2f).roundToInt(),
                        y = bubbleTopPx.roundToInt()
                    )
                }
                .size(bubbleSize)
                .shadow(elevation = 6.dp, shape = CircleShape)
                .clip(CircleShape)
                .clickable {
                    onSelectTab(activePage)
                },
            shape = CircleShape,
            color = activeBubbleColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                val activeTab = tabs[activePage]
                Icon(
                    imageVector = activeTab.icon,
                    contentDescription = labelFor(activeTab),
                    tint = activeIconColor,
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }
}
