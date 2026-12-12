package fi.sakky.wilmafast.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class RulmaTab(val baseLabel: String) {
    Schedule("Schedule"),
    Messages("Messages"),
    Exams("Exams")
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

    LaunchedEffect(selectedTab) {
        val clamped = selectedTab.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != clamped) {
            pagerState.animateScrollToPage(clamped)
        }
    }

    // Report the settled page only, so a fling does not recompose the whole
    // scaffold on every intermediate page.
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
            // Compose only the visible tab on the first frame. The neighbouring
            // tabs are built when the user actually swipes towards them.
            beyondViewportPageCount = 0,
            key = { tabs[it] }
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 88.dp)
            ) {
                when (tabs[page]) {
                    RulmaTab.Schedule -> scheduleContent()
                    RulmaTab.Messages -> messagesContent()
                    RulmaTab.Exams -> examsContent()
                }
            }
        }

        RulmaBottomBar(
            tabs = tabs,
            pagerState = pagerState,
            messagesCount = messagesCount,
            examsCount = examsCount,
            onSelectTab = onSelectedTabChange,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun RulmaBottomBar(
    tabs: List<RulmaTab>,
    pagerState: PagerState,
    messagesCount: Int,
    examsCount: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activePage = pagerState.currentPage

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == activePage
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelFor(tab, messagesCount, examsCount),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun labelFor(tab: RulmaTab, messagesCount: Int, examsCount: Int): String =
    when (tab) {
        RulmaTab.Schedule -> tab.baseLabel
        RulmaTab.Messages -> "${tab.baseLabel} ($messagesCount)"
        RulmaTab.Exams -> "${tab.baseLabel} ($examsCount)"
    }
