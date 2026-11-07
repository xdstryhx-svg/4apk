/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.StreamBundle
import com.aurora.gplayapi.model.StreamCluster
import com.aurora.store.R
import com.aurora.store.compose.composable.app.AppListItem
import com.aurora.store.compose.composable.app.LargeAppListItem
import com.aurora.store.compose.preview.ThemePreviewProvider
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged

private const val LOAD_MORE_THRESHOLD = 2

@Composable
fun StreamCarousel(
    modifier: Modifier = Modifier,
    streamBundle: StreamBundle?,
    filterSingleAppClusters: Boolean = true,
    lazyListState: LazyListState = rememberLazyListState(),
    onHeaderClick: (StreamCluster) -> Unit = {},
    onAppClick: (App) -> Unit = {},
    onClusterScrolled: (StreamCluster) -> Unit = {},
    onScrolledToEnd: () -> Unit = {}
) {
    val bundleLoaded = streamBundle != null
    LaunchedEffect(lazyListState, bundleLoaded) {
        snapshotFlow {
            val last = lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = lazyListState.layoutInfo.totalItemsCount
            last >= total - LOAD_MORE_THRESHOLD
        }.distinctUntilChanged().collect { reachedEnd ->
            if (reachedEnd && bundleLoaded) onScrolledToEnd()
        }
    }

    if (streamBundle == null) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            state = lazyListState,
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))
        ) {
            items(5) { ShimmerCarouselSection() }
        }
        return
    }

    val clusters = streamBundle.clusters
        .distinctBy { it.id }
        .map { cluster -> cluster.copy(apps = cluster.apps.distinctBy { it.packageName }) }
        .filter { cluster ->
            cluster.apps.isNotEmpty() &&
                cluster.title.isNotBlank() &&
                (!filterSingleAppClusters || cluster.apps.size > 1)
        }

    if (clusters.isEmpty()) {
        Placeholder(
            modifier = modifier,
            painter = painterResource(R.drawable.ic_apps),
            message = stringResource(R.string.no_apps_available)
        )
        return
    }

    val rowFocus = rememberRowFocusAnchor()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .onFocusChanged { if (!it.hasFocus) rowFocus.reset() },
        state = lazyListState,
        verticalArrangement = Arrangement.spacedBy(
            if (clusters.size == 1) 0.dp else dimensionResource(R.dimen.spacing_xsmall)
        )
    ) {
        if (clusters.size == 1) {
            val apps = clusters.first().apps
            items(count = apps.size, key = { apps[it].id }) { index ->
                LargeAppListItem(
                    app = apps[index],
                    onClick = { onAppClick(apps[index]) }
                )
            }
        } else {
            clusters.forEach { cluster ->
                item(key = "header_${cluster.id}") {
                    SectionHeader(
                        title = cluster.title,
                        onClick = if (cluster.browseUrl.isNotBlank()) {
                            { onHeaderClick(cluster) }
                        } else {
                            null
                        }
                    )
                }
                item(key = "row_${cluster.id}") {
                    ClusterRow(
                        cluster = cluster,
                        rowFocus = rowFocus,
                        onAppClick = onAppClick,
                        onClusterScrolled = onClusterScrolled
                    )
                }
            }
        }

        if (streamBundle.hasNext()) {
            item(key = "shimmer_footer") { ShimmerCarouselSection() }
        }
    }
}

/**
 * Where across the screen the D-pad left the app rows of one list. Moving up or down into a row,
 * also over a section title in between, lands on the app at that place, the way the apps line up
 * on screen: from the second app of a row to the second app of the next.
 */
@Stable
class RowFocusAnchor internal constructor() {
    internal var x by mutableStateOf<Float?>(null)

    /** Forgets the place, e.g. once focus leaves the list: rows then start at their first app */
    fun reset() {
        x = null
    }
}

@Composable
fun rememberRowFocusAnchor(): RowFocusAnchor = remember { RowFocusAnchor() }

@Composable
internal fun ClusterRow(
    cluster: StreamCluster,
    rowFocus: RowFocusAnchor = rememberRowFocusAnchor(),
    onAppClick: (App) -> Unit = {},
    onClusterScrolled: (StreamCluster) -> Unit = {}
) {
    val rowState = rememberLazyListState()
    val reachedEnd by remember {
        derivedStateOf {
            val last = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = rowState.layoutInfo.totalItemsCount
            last >= total - LOAD_MORE_THRESHOLD
        }
    }

    LaunchedEffect(reachedEnd) {
        if (reachedEnd && cluster.hasNext()) onClusterScrolled(cluster)
    }

    // With the D-pad, focus coming into the row from above or below goes to the app in view at
    // the place where it left a row (see RowFocusAnchor), or else to the first app in view, not
    // to the app that happens to sit below the middle of the full-width title above it
    val entry = remember { FocusRequester() }
    val centers = remember { mutableStateMapOf<Int, Float>() }
    var focusedIndex by remember { mutableIntStateOf(-1) }
    val entryIndex by remember {
        derivedStateOf {
            val inView = rowState.layoutInfo.visibleItemsInfo.map { it.index }
            val anchor = rowFocus.x
            inView
                .filter { it in centers }
                .minByOrNull { if (anchor == null) it.toFloat() else abs(centers[it]!! - anchor) }
                ?: rowState.firstVisibleItemIndex
        }
    }
    val towardsEnd = when (LocalLayoutDirection.current) {
        LayoutDirection.Ltr -> FocusDirection.Right
        LayoutDirection.Rtl -> FocusDirection.Left
    }
    LazyRow(
        modifier = Modifier
            .focusProperties {
                onEnter = {
                    val vertical = requestedFocusDirection == FocusDirection.Up ||
                        requestedFocusDirection == FocusDirection.Down
                    if (vertical) entry.requestFocus()
                }
                // Past the last app, focus search took anything further out, mostly an icon of
                // the top bar
                onExit = { if (requestedFocusDirection == towardsEnd) cancelFocusChange() }
            }
            .focusGroup(),
        state = rowState,
        contentPadding = PaddingValues(horizontal = dimensionResource(R.dimen.spacing_small)),
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
    ) {
        itemsIndexed(
            items = cluster.apps.distinctBy { it.packageName },
            key = { _, app -> app.packageName }
        ) { index, app ->
            AppListItem(
                modifier = Modifier
                    .then(if (index == entryIndex) Modifier.focusRequester(entry) else Modifier)
                    .onGloballyPositioned {
                        val x = it.boundsInWindow().center.x
                        centers[index] = x
                        if (index == focusedIndex) rowFocus.x = x
                    }
                    .onFocusChanged {
                        if (it.isFocused) {
                            focusedIndex = index
                            rowFocus.x = centers[index]
                        } else if (focusedIndex == index) {
                            focusedIndex = -1
                        }
                    },
                app = app,
                onClick = { onAppClick(app) }
            )
        }
        if (cluster.hasNext()) {
            item(key = "shimmer_${cluster.id}") { ShimmerAppListItem() }
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun StreamCarouselLoadingPreview() {
    StreamCarousel(streamBundle = null)
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun StreamCarouselEmptyPreview() {
    StreamCarousel(streamBundle = StreamBundle.EMPTY)
}
