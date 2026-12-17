package com.lumina.gallery

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun <T> prepareMedia(vararg inputs: Any?, prepare: suspend () -> T): T? {
    val result = remember(*inputs) { mutableStateOf<T?>(null) }
    LaunchedEffect(result) {
        result.value = withContext(Dispatchers.Default) { prepare() }
    }
    return result.value
}

@Composable fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: ()->Unit) {
    IconButton(onClick=onClick,enabled=enabled) { Icon(icon,label) }
}
@Composable fun BrandMark(modifier: Modifier = Modifier) {
    val artwork = if (LocalLuminaDarkTheme.current) R.drawable.ic_lumina else R.drawable.ic_lumina_light
    Image(painterResource(artwork), "Lumina logo", modifier.clip(RoundedCornerShape(18.dp)))
}
@Composable fun EmptyState(icon: ImageVector, title: String, message: String, action: String? = null, onAction: ()->Unit = {}) {
    Column(Modifier.fillMaxSize().padding(32.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Box(Modifier.size(88.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha=.17f),Pink.copy(alpha=.12f)))),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(34.dp),tint=MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp)); Text(title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp)); Text(message,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        if(action!=null) { Spacer(Modifier.height(24.dp)); Button(onClick=onAction) { Text(action) } }
    }
}
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(3)

@Composable fun MediaThumbnail(media: Media, modifier: Modifier = Modifier, selected: Boolean = false, favorite: Boolean = false,
    loadMedia: Boolean = true, onClick: ()->Unit, onLongClick: ()->Unit = onClick) {
    val context = LocalContext.current
    val request = remember(context, media.uri, media.video, media.vault, media.modified, media.generation) {
        ImageRequest.Builder(context).data(media.uri)
            .apply {
                if (media.video) {
                    // MediaStore content URIs identify clips by ID, with no filename extension.
                    decoderFactory { result, options, _ -> VideoFrameDecoder(result.source, options) }
                }
                if (!media.vault) memoryCacheKey("grid:${media.uri}:${media.modified}:${media.generation}")
            }
            .diskCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .memoryCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .crossfade(false)
            .fetcherDispatcher(thumbnailDispatcher)
            .decoderDispatcher(thumbnailDispatcher)
            .build()
    }
    var preview by remember(request) { mutableStateOf<Boolean?>(null) }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainer).combinedClickable(role=androidx.compose.ui.semantics.Role.Button,onClick=onClick,onLongClickLabel="Select item",onLongClick=onLongClick)) {
        if (loadMedia || preview == true) AsyncImage(model = request, contentDescription = if (preview == true) media.name else null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { preview = true }, onError = { preview = false })
        if (preview == false) {
            Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.BrokenImage, "Preview unavailable")
                Text(media.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
            }
        } else if (preview == null) {
            Icon(Icons.Rounded.Image, null, Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.outline.copy(alpha = .4f))
        }
        if(media.video) Surface(Modifier.align(Alignment.BottomEnd).padding(5.dp),color=androidx.compose.ui.graphics.Color.Black.copy(alpha=.6f),shape=RoundedCornerShape(4.dp)) {
            Text(durationLabel(media.duration),Modifier.padding(horizontal=5.dp,vertical=2.dp),color=androidx.compose.ui.graphics.Color.White,style=MaterialTheme.typography.labelSmall)
        }
        if(favorite) Icon(Icons.Rounded.Favorite,"Favorite",Modifier.align(Alignment.BottomStart).padding(6.dp).size(16.dp),tint=androidx.compose.ui.graphics.Color.White)
        if(selected) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha=.25f))); Icon(Icons.Rounded.CheckCircle,"Selected",Modifier.align(Alignment.TopEnd).padding(7.dp),tint=MaterialTheme.colorScheme.primary) }
    }
}
internal data class TimelineEntries(
    val groups: Map<String, List<Media>>,
    val months: List<TimelineMonth>,
    val keys: List<String?>
)

internal class MediaTimelineCache {
    var previous: TimelineEntries? = null

    fun group(items: List<Media>, old: TimelineEntries?): TimelineEntries {
        val groups = items.groupBy { it.day }.mapValues { (day, media) ->
            old?.groups?.get(day)?.takeIf { it == media } ?: media
        }
        val keys = buildList(items.size + groups.size) {
            for (group in groups.values) {
                add(null) // Full-width date header.
                for (media in group) add(media.key)
            }
        }
        return TimelineEntries(groups, timelineMonths(groups.values), keys)
    }
}

private data class ScrollSelection(val key: String, val anchorIndex: Int, val initialLastVisibleIndex: Int)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberMediaGridState(): LazyGridState {
    val prefetch = remember { LazyGridPrefetchStrategy(nestedPrefetchItemCount = 2) }
    return rememberLazyGridState(prefetchStrategy = prefetch)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun MediaGrid(
    items: List<Media>, selected: Set<String>, favorites: Set<String>, dated: Boolean,
    columns: Int = 3, isHome: Boolean = false, onExtendSelection: ((List<String>) -> Unit)? = null,
    selectionVersion: Int = 0,
    jumpTo: PhotoPeriod? = null, onJumpHandled: () -> Unit = {}, onZoomOut: (() -> Unit)? = null,
    gridState: LazyGridState = rememberMediaGridState(),
    timelineCache: MediaTimelineCache = remember { MediaTimelineCache() },
    onPresented: (() -> Unit)? = null,
    onClick: (Media) -> Unit, onSelect: (Media) -> Unit
) {
    val timeline = remember(items, dated) { mutableStateOf<TimelineEntries?>(null) }
    LaunchedEffect(timeline) {
        if (dated) {
            val previous = timelineCache.previous
            val updated = withContext(Dispatchers.Default) { timelineCache.group(items, previous) }
            timelineCache.previous = updated
            timeline.value = updated
        }
    }
    val index = timeline.value
    // An empty timeline during regrouping must not replace the grid's visible item anchor.
    if (dated && index == null) return
    val presented by rememberUpdatedState(onPresented)
    if (onPresented != null) LaunchedEffect(index, items) {
        withFrameNanos { }
        withFrameNanos { }
        presented?.invoke()
    }
    LaunchedEffect(jumpTo, index) {
        if (jumpTo != null && index != null) {
            val target = withContext(Dispatchers.Default) {
                var position = 0
                for (group in index.groups.values) {
                    if (jumpTo.matches(group.first())) return@withContext position
                    position += group.size + 1
                }
                null
            }
            if (target != null) gridState.requestScrollToItem(target)
            onJumpHandled()
        }
    }
    var scrollSelection by remember(items, index, columns, selectionVersion) { mutableStateOf<ScrollSelection?>(null) }
    val extendSelection by rememberUpdatedState(onExtendSelection)
    val activeSelection = scrollSelection?.takeIf { it.key in selected }
    LaunchedEffect(activeSelection) {
        if (activeSelection == null) {
            scrollSelection = null
            return@LaunchedEffect
        }
        var nextIndex = activeSelection.anchorIndex + 1
        snapshotFlow {
            if (gridState.isScrollInProgress) gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index else null
        }.collect { lastVisible ->
            if (scrollSelection == activeSelection && lastVisible != null &&
                lastVisible > activeSelection.initialLastVisibleIndex && lastVisible >= nextIndex
            ) {
                val keys = (nextIndex..lastVisible).mapNotNull { position ->
                    if (dated) index?.keys?.getOrNull(position) else items.getOrNull(position)?.key
                }
                nextIndex = lastVisible + 1
                if (keys.isNotEmpty()) extendSelection?.invoke(keys)
            }
        }
    }
    val selectTile: (Media) -> Unit = { media ->
        scrollSelection = if (onExtendSelection != null && media.key !in selected) {
            val visible = gridState.layoutInfo.visibleItemsInfo
            visible.firstOrNull { it.key == media.key }?.let {
                ScrollSelection(media.key, it.index, visible.last().index)
            }
        } else null
        onSelect(media)
    }
    val clickTile: (Media) -> Unit = { media ->
        scrollSelection = null
        onClick(media)
    }
    val zoomOut by rememberUpdatedState(onZoomOut)
    val dragged = gridState.interactionSource.collectIsDraggedAsState()
    val flinging = remember(gridState, dragged) { derivedStateOf { gridState.isScrollInProgress && !dragged.value } }
    val zoomGesture = if (onZoomOut == null) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var scale = 1f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } < 2) scale = 1f
                else {
                    scale *= event.calculateZoom()
                    if (scale < .8f) {
                        event.changes.forEach { it.consume() }
                        zoomOut?.invoke()
                        break
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    val gridModifier = Modifier.fillMaxSize().then(zoomGesture).photosScrollFrameRate(isHome, gridState)
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(columns=GridCells.Fixed(columns),state=gridState,modifier=gridModifier,contentPadding=PaddingValues(start=12.dp,end=12.dp,bottom=24.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            if (dated) {
                index?.groups?.forEach { (day, group) ->
                    item(key = "date:$day", span = { GridItemSpan(maxLineSpan) }, contentType = "date") {
                        Text(day, Modifier.padding(top=22.dp,bottom=12.dp,start=3.dp),
                            style=MaterialTheme.typography.labelLarge, color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    mediaTiles(group, selected, favorites, gridState, flinging, clickTile, selectTile)
                }
            } else {
                mediaTiles(items, selected, favorites, gridState, flinging, clickTile, selectTile)
            }
        }
        if (index != null) TimelineScrollHandle(gridState, index.months, index.keys.lastIndex) { scrollSelection = null }
    }
}

@Composable
private fun Modifier.photosScrollFrameRate(isHome: Boolean, grid: LazyGridState): Modifier {
    if (!isHome || !grid.isScrollInProgress) return this
    val display = LocalView.current.display ?: return this
    val active = display.mode
    val rates = display.supportedModes.filter {
        it.physicalWidth == active.physicalWidth && it.physicalHeight == active.physicalHeight
    }
    val preferred = rates.firstOrNull { kotlin.math.abs(it.refreshRate - 120f) < 1f }
        ?: rates.firstOrNull { kotlin.math.abs(it.refreshRate - 90f) < 1f }
    return preferredFrameRate(preferred?.refreshRate ?: 0f)
}

private fun LazyGridScope.mediaTiles(
    media: List<Media>,
    selected: Set<String>,
    favorites: Set<String>,
    grid: LazyGridState,
    flinging: State<Boolean>,
    onClick: (Media) -> Unit,
    onSelect: (Media) -> Unit
) {
    items(media, key = { it.key }, contentType = { "thumbnail" }) { item ->
        val loadMedia by remember(grid, item.key, item.video, flinging) {
            derivedStateOf {
                (!item.video || !flinging.value) && grid.layoutInfo.visibleItemsInfo.any { it.key == item.key }
            }
        }
        MediaThumbnail(item, Modifier.aspectRatio(1f), item.key in selected, item.key in favorites,
            loadMedia = loadMedia,
            onClick = { onClick(item) }, onLongClick = { onSelect(item) })
    }
}
@Composable fun SettingRow(icon: ImageVector, title: String, subtitle: String, trailing: @Composable (() -> Unit)? = null, onClick: ()->Unit) {
    Surface(onClick=onClick,color=MaterialTheme.colorScheme.surfaceContainer,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) { Text(title,style=MaterialTheme.typography.titleSmall); Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            if(trailing!=null) trailing() else Icon(Icons.Rounded.ChevronRight,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.outline)
        }
    }
}
