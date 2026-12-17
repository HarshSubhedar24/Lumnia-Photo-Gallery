package com.lumina.gallery

import android.content.Context
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TimeBar
import androidx.media3.ui.R as Media3Ui
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ViewerScreen(items: List<Media>,initial: Media,favorites: Set<String>,onClose: ()->Unit,onAction: (String,Media)->Unit) {
    if(items.isEmpty()) { LaunchedEffect(Unit) { onClose() }; return }
    val pager=rememberPagerState(initialPage=items.indexOfFirst { it.key==initial.key }.coerceAtLeast(0),pageCount={ items.size })
    val scope=rememberCoroutineScope(); val app=LuminaApplication.instance
    val positions=remember { mutableMapOf<String,Long>() }
    val videoMuted = remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(false) }
    val slideshowLifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(slideshowLifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP) slideshow=false }
        slideshowLifecycle.addObserver(observer); onDispose { slideshowLifecycle.removeObserver(observer) }
    }
    val media=items[pager.currentPage.coerceAtMost(items.lastIndex)]
    val context = LocalContext.current
    val nextPhoto = items.getOrNull(pager.settledPage + 1)?.takeUnless { it.video || it.vault || media.vault }
    DisposableEffect(nextPhoto, context) {
        val preview = nextPhoto?.let {
            context.imageLoader.enqueue(ImageRequest.Builder(context).data(it.uri).size(384)
                .memoryCacheKey(viewerPreviewKey(it)).build())
        }
        onDispose { preview?.dispose() }
    }
    LaunchedEffect(slideshow,pager.currentPage) {
        if(slideshow) {
            delay(app.preferences.getInt("slide_seconds",5)*1000L)
            val next=(pager.currentPage+1 until items.size).firstOrNull { !items[it].video }
                ?: if(app.preferences.getBoolean("slide_loop",true)) items.indexOfFirst { !it.video }.takeIf { it>=0 } else null
            if(next==null) slideshow=false else pager.scrollToPage(next)
        }
    }
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,securePolicy=if(media.vault) androidx.compose.ui.window.SecureFlagPolicy.SecureOn else androidx.compose.ui.window.SecureFlagPolicy.Inherit)) {
        PreferLuminaDialogRefreshRate()
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val wide = maxWidth >= 600.dp
            val detailsWidth = (maxWidth * .36f).coerceAtMost(320.dp)
            var peekDetails by remember(wide) { mutableStateOf(wide) }
            BackHandler { if (peekDetails && !wide) peekDetails = false else onClose() }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
            HorizontalPager(pager,modifier=Modifier.fillMaxSize(),key={ items[it].key },beyondViewportPageCount=0) { index ->
                val item=items[index]
                if (item.video) {
                    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                        VideoPlayer(item, index == pager.settledPage, positions, autoPlay = true, muted = videoMuted)
                    }
                } else ZoomImage(item, sharp = index == pager.settledPage, onSwipeUp = {
                    if (index == pager.settledPage) peekDetails = true
                }) { chrome = !chrome }
            }
            if(chrome) {
                Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.68f)).statusBarsPadding().align(Alignment.TopCenter)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        CompositionLocalProvider(LocalContentColor provides Color.White) {
                            ActionIcon(Icons.Rounded.ArrowBack,"Close viewer",onClick=onClose)
                            Column(Modifier.weight(1f)) { Text(media.name,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall,color=Color.White); Text("${pager.currentPage+1} / ${items.size}",style=MaterialTheme.typography.bodySmall,color=Color.LightGray) }
                            Box {
                                ActionIcon(Icons.Rounded.MoreVert,"Media options") { menu=true }
                                DropdownMenu(menu,{ menu=false }) {
                                    val entries = when {
                                        media.vault -> buildList {
                                            if (media.video) add("info" to "Details")
                                            add("vaultRecover" to "Recover to Gallery")
                                            add("export" to "Export private file")
                                            add("delete" to "Delete permanently")
                                        }
                                        media.video -> listOf(
                                            "favorite" to if (media.key in favorites) "Remove from favorites" else "Favorite",
                                            "edit" to "Trim video", "share" to "Share", "info" to "Details",
                                            "copy" to "Copy to folder", "move" to "Move to folder", "vault" to "Add to vault",
                                            "trash" to "Move to Trash"
                                        )
                                        else -> listOf("album" to "Add to album", "tag" to "Edit tags", "copy" to "Copy to folder",
                                            "move" to "Move to folder", "vault" to "Add to vault", "hide" to "Hide this folder")
                                    }
                                    entries.forEach { (key, label) ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = {
                                            menu = false
                                            if (key == "edit" || key == "trash" || key == "delete") slideshow = false
                                            if (key == "info" && wide) peekDetails = true else onAction(key, media)
                                        })
                                    }
                                    if (!media.vault && !media.video) {
                                        DropdownMenuItem(
                                            text = { Text(if (slideshow) "Pause slideshow" else "Start slideshow") },
                                            onClick = {
                                                menu = false
                                                slideshow = !slideshow
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!media.video) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha=.72f)).navigationBarsPadding().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        if(!media.vault) {
                            ViewerAction(if(media.key in favorites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,"Favorite") { onAction("favorite",media) }
                            ViewerAction(Icons.Rounded.Edit,"Edit") { slideshow=false; onAction("edit",media) }
                            ViewerAction(Icons.Rounded.Share,"Share") { onAction("share",media) }
                        }
                        ViewerAction(Icons.Rounded.Info,"Details") {
                            if (wide) peekDetails = true else onAction("info",media)
                        }
                        ViewerAction(Icons.Rounded.DeleteOutline,if(media.vault) "Delete" else "Trash") { slideshow=false; onAction(if(media.vault) "delete" else "trash",media) }
                    }
                }
                if(items.size>1) Row(Modifier.align(Alignment.Center).fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    FilledTonalIconButton(onClick={ scope.launch { pager.animateScrollToPage((pager.currentPage-1).coerceAtLeast(0)) } },enabled=pager.currentPage>0) { Icon(Icons.Rounded.ChevronLeft,"Previous item") }
                    FilledTonalIconButton(onClick={ scope.launch { pager.animateScrollToPage((pager.currentPage+1).coerceAtMost(items.lastIndex)) } },enabled=pager.currentPage<items.lastIndex) { Icon(Icons.Rounded.ChevronRight,"Next item") }
                }
            }
            if(slideshow) TextButton(onClick={ slideshow=false; chrome=true },modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding()) { Text("Pause slideshow",color=Color.White) }
                }
                if (wide && peekDetails) {
                    Surface(Modifier.width(detailsWidth).fillMaxHeight()) {
                        MediaDetailsPanel(media, Modifier.statusBarsPadding().navigationBarsPadding()) { peekDetails = false }
                    }
                }
            }
            if (!wide && peekDetails) {
                ModalBottomSheet(
                    onDismissRequest = { peekDetails = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    properties = ModalBottomSheetProperties(
                        securePolicy = if (media.vault) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit
                    )
                ) {
                    PreferLuminaDialogRefreshRate()
                    MediaDetailsPanel(media, Modifier.fillMaxWidth()) { peekDetails = false }
                }
            }
        }
    }
}
@Composable private fun ViewerAction(icon: androidx.compose.ui.graphics.vector.ImageVector,label: String,onClick: ()->Unit) {
    Column(horizontalAlignment=Alignment.CenterHorizontally) { ActionIcon(icon,label,onClick=onClick); Text(label,style=MaterialTheme.typography.labelSmall,color=Color.White) }
}
private fun viewerPreviewKey(media: Media) = "viewer-preview:${media.uri}:${media.modified}:${media.generation}"

@Composable
internal fun PhotoLoadingIndicator() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(140L)
        visible = true
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (visible) BrandMark(Modifier.size(28.dp), accessibilityLabel = "Loading photo")
    }
}

@Composable private fun ZoomImage(media: Media, sharp: Boolean, onSwipeUp: () -> Unit, onTap: ()->Unit) {
    var scale by remember(media.key) { mutableFloatStateOf(1f) }; var offset by remember(media.key) { mutableStateOf(Offset.Zero) }
    val context=LocalContext.current
    val showDetails by rememberUpdatedState(onSwipeUp)
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        val width=constraints.maxWidth.toFloat(); val height=constraints.maxHeight.toFloat()
        val edge = if (sharp) maxOf(width, height).toInt().coerceIn(384, 2560) else 384
        val request = remember(context, media, edge, sharp) {
            ImageRequest.Builder(context).data(media.uri).size(edge)
                .diskCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
                .memoryCachePolicy(if (media.vault || sharp) CachePolicy.DISABLED else CachePolicy.ENABLED)
                .apply {
                    if (!media.vault) {
                        val previewKey = viewerPreviewKey(media)
                        val cachedPreview = sharp && context.imageLoader.memoryCache?.get(MemoryCache.Key(previewKey)) != null
                        placeholderMemoryCacheKey(if (cachedPreview) previewKey else gridThumbnailKey(media))
                        if (!sharp) memoryCacheKey(previewKey)
                    }
                }.build()
        }
        val imageTransform = Modifier.graphicsLayer { scaleX=scale; scaleY=scale; translationX=offset.x; translationY=offset.y }
        SubcomposeAsyncImage(model=request,
            contentDescription=media.name,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize()
                .pointerInput(media.key) { detectTapGestures(onTap={ onTap() },onDoubleTap={ scale=if(scale>1f) 1f else 3f; offset=Offset.Zero }) }
                .pointerInput(media.key) { awaitEachGesture {
                    awaitFirstDown(requireUnconsumed=false)
                    var travel = Offset.Zero
                    var canReveal = scale <= 1f
                    do {
                        val event=awaitPointerEvent()
                        if(event.changes.count { it.pressed }>1 || scale>1f) {
                            canReveal = false
                            scale=(scale*event.calculateZoom()).coerceIn(1f,8f)
                            val pan=event.calculatePan()
                            offset=if(scale<=1f) Offset.Zero else Offset((offset.x+pan.x).coerceIn(-width*(scale-1)/2,width*(scale-1)/2),(offset.y+pan.y).coerceIn(-height*(scale-1)/2,height*(scale-1)/2))
                            event.changes.forEach { it.consume() }
                        } else if (canReveal) {
                            val change = event.changes.first()
                            if (change.isConsumed || !change.pressed) canReveal = false
                            else {
                                travel += change.positionChange()
                                if (kotlin.math.abs(travel.x) > viewConfiguration.touchSlop &&
                                    kotlin.math.abs(travel.x) >= kotlin.math.abs(travel.y)) canReveal = false
                                if (canReveal && travel.y < -72.dp.toPx() && -travel.y > kotlin.math.abs(travel.x) * 1.4f) {
                                    change.consume()
                                    showDetails()
                                    break
                                }
                            }
                        }
                    } while(event.changes.any { it.pressed })
                } },
            loading={
                if (painter.state.painter != null) SubcomposeAsyncImageContent(modifier = imageTransform)
                else PhotoLoadingIndicator()
            }, success = { SubcomposeAsyncImageContent(modifier = imageTransform) },
            error={ Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(40.dp)) {
                Icon(Icons.Rounded.BrokenImage,null,tint=Color.LightGray); Text("Preview unavailable",color=Color.White); Text("This format may require a device decoder. Swipe to continue.",color=Color.LightGray)
            } })
        if (sharp) RegionDetail(media,scale,offset,width,height,Modifier.fillMaxSize())
    }
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable fun VideoPlayer(
    media: Media,
    active: Boolean,
    positions: MutableMap<String, Long> = remember { mutableMapOf() },
    clipStart: Long = 0,
    clipEnd: Long = 0,
    autoPlay: Boolean = false,
    muted: MutableState<Boolean> = remember { mutableStateOf(false) }
) {
    val context=LocalContext.current; val lifecycle=LocalLifecycleOwner.current.lifecycle
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP) foreground=false else if(event==Lifecycle.Event.ON_START) foreground=true }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer) }
    }
    var shouldPlay by remember(media.key, active, clipStart, clipEnd, autoPlay) { mutableStateOf(autoPlay) }
    if(active && foreground) {
        var previewPosition by remember(media.key, clipStart, clipEnd) { mutableStateOf<Long?>(null) }
        val player = remember(media.key, media.uri, clipStart, clipEnd) {
            ExoPlayer.Builder(context).build().apply {
                val item = MediaItem.Builder().setUri(media.uri).apply {
                    if (clipEnd > clipStart) setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(clipStart).setEndPositionMs(clipEnd).build()
                    )
                }.build()
                setMediaItem(item)
                seekTo(if (clipEnd > 0) 0 else positions[media.key] ?: 0)
                volume = if (muted.value) 0f else 1f
                playWhenReady = shouldPlay
                prepare()
            }
        }
        var error by remember(player) { mutableStateOf<String?>(null) }
        DisposableEffect(player) {
            val listener=object: Player.Listener { override fun onPlayerError(e: PlaybackException) { error="Playback unavailable: ${e.errorCodeName}" } }
            player.addListener(listener)
            onDispose {
                shouldPlay = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                positions[media.key] = if (player.playbackState == Player.STATE_ENDED) 0 else player.currentPosition
                player.removeListener(listener)
                player.release()
            }
        }
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            AndroidView(
                factory = { VideoControlsView(it, { muted.value = !muted.value }) { previewPosition = it } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { it.player = null },
                update = {
                    it.player = player
                    it.updateVolume(muted.value)
                }
            )
            previewPosition?.let { position ->
                VideoSeekPreview(media, position + clipStart, position,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp))
            }
            error?.let { Text(it,Modifier.background(Color.Black.copy(alpha=.8f)).padding(20.dp),color=Color.White) }
        }
    }
}

private val seekPreviewDispatcher = Dispatchers.IO.limitedParallelism(1)

@OptIn(FlowPreview::class)
@Composable
private fun VideoSeekPreview(media: Media, framePosition: Long, displayedPosition: Long, modifier: Modifier) {
    val context = LocalContext.current
    val bucket = framePosition / 250 * 250
    var frame by remember(media.key) { mutableLongStateOf(bucket) }
    val latestBucket by rememberUpdatedState(bucket)
    LaunchedEffect(media.key) {
        snapshotFlow { latestBucket }.sample(100).collect { frame = it }
    }
    val request = remember(context, media, frame) {
        ImageRequest.Builder(context).data(media.uri).size(320, 180)
            .videoFrameMillis(frame)
            .decoderFactory { result, options, _ -> VideoFrameDecoder(result.source, options) }
            .decoderDispatcher(seekPreviewDispatcher)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .apply { if (!media.vault) memoryCacheKey("seek:${media.uri}:${media.modified}:${media.generation}:$frame") }
            .build()
    }
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = Color.Black.copy(alpha = .88f)) {
        Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AsyncImage(model = request, contentDescription = "Seek preview", contentScale = ContentScale.Fit,
                modifier = Modifier.width(128.dp).aspectRatio(16f / 9))
            Text(durationLabel(displayedPosition), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class VideoControlsView(context: Context, toggleMute: () -> Unit, onScrub: (Long?) -> Unit) : PlayerView(context) {
    private val volumeButton = ImageButton(context, null, 0, Media3Ui.style.ExoStyledControls_Button_Bottom)

    init {
        useController = true
        setShowNextButton(false)
        setShowPreviousButton(false)
        val settings = findViewById<ImageButton>(Media3Ui.id.exo_settings)
        val controls = settings.parent as LinearLayout
        controls.addView(volumeButton, controls.indexOfChild(settings), LinearLayout.LayoutParams(settings.layoutParams))
        volumeButton.setOnClickListener { toggleMute() }
        (findViewById<android.view.View>(Media3Ui.id.exo_progress) as? TimeBar)?.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) = onScrub(position)
            override fun onScrubMove(timeBar: TimeBar, position: Long) = onScrub(position)
            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) = onScrub(null)
        })
    }

    fun updateVolume(muted: Boolean) {
        player?.volume = if (muted) 0f else 1f
        volumeButton.setImageResource(if (muted) R.drawable.ic_video_muted else R.drawable.ic_video_volume)
        volumeButton.contentDescription = context.getString(if (muted) R.string.video_unmute else R.string.video_mute)
    }
}
