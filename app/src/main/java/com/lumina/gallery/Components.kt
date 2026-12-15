package com.lumina.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest

@Composable fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: ()->Unit) {
    IconButton(onClick=onClick,enabled=enabled) { Icon(icon,label) }
}
@Composable fun BrandMark(modifier: Modifier = Modifier) { Image(painterResource(R.drawable.ic_lumina),"Lumina logo",modifier.clip(RoundedCornerShape(18.dp))) }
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
@Composable fun MediaThumbnail(media: Media, modifier: Modifier = Modifier, selected: Boolean = false, favorite: Boolean = false, onClick: ()->Unit, onLongClick: ()->Unit = onClick) {
    val context = LocalContext.current
    val request = remember(context, media.uri, media.video, media.vault, media.modified) {
        ImageRequest.Builder(context).data(media.uri)
            .apply {
                if (media.video) {
                    // MediaStore content URIs identify clips by ID, with no filename extension.
                    decoderFactory { result, options, _ -> VideoFrameDecoder(result.source, options) }
                }
                if (!media.vault) memoryCacheKey("grid:${media.uri}:${media.modified}")
            }
            .diskCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .memoryCachePolicy(if (media.vault) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .crossfade(false)
            .size(360)
            .build()
    }
    var loaded by remember(request) { mutableStateOf(false) }
    var failed by remember(request) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainer).combinedClickable(role=androidx.compose.ui.semantics.Role.Button,onClick=onClick,onLongClickLabel="Select item",onLongClick=onLongClick)) {
        AsyncImage(model = request, contentDescription = if (loaded) media.name else null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true; failed = false }, onError = { loaded = false; failed = true })
        if (failed) {
            Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.BrokenImage, "Preview unavailable")
                Text(media.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
            }
        } else if (!loaded) {
            Icon(Icons.Rounded.Image, null, Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.outline.copy(alpha = .4f))
        }
        if(media.video) Surface(Modifier.align(Alignment.BottomEnd).padding(5.dp),color=androidx.compose.ui.graphics.Color.Black.copy(alpha=.6f),shape=RoundedCornerShape(4.dp)) {
            Text(durationLabel(media.duration),Modifier.padding(horizontal=5.dp,vertical=2.dp),color=androidx.compose.ui.graphics.Color.White,style=MaterialTheme.typography.labelSmall)
        }
        if(favorite) Icon(Icons.Rounded.Favorite,"Favorite",Modifier.align(Alignment.BottomStart).padding(6.dp).size(16.dp),tint=androidx.compose.ui.graphics.Color.White)
        if(selected) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha=.25f))); Icon(Icons.Rounded.CheckCircle,"Selected",Modifier.align(Alignment.TopEnd).padding(7.dp),tint=MaterialTheme.colorScheme.primary) }
    }
}
@Composable fun MediaGrid(items: List<Media>, selected: Set<String>, favorites: Set<String>, dated: Boolean, columns: Int = 3, onClick: (Media)->Unit, onSelect: (Media)->Unit) {
    val gridState=rememberLazyGridState()
    val view = LocalView.current
    LaunchedEffect(gridState, view) {
        val previousRate = view.requestedFrameRate
        try {
            snapshotFlow { gridState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) {
                    val display = view.display
                    val mode = display?.mode
                    val highestRate = display?.supportedModes?.filter {
                        mode != null && it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight
                    }?.maxOfOrNull { it.refreshRate }
                    view.requestedFrameRate = highestRate ?: android.view.View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                } else {
                    view.requestedFrameRate = previousRate
                }
            }
        } finally {
            view.requestedFrameRate = previousRate
        }
    }
    val dayGroups = remember(items, dated) { if (dated) items.groupBy { it.day } else emptyMap() }
    val months = remember(dayGroups) { timelineMonths(dayGroups.values) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(columns=GridCells.Fixed(columns),state=gridState,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(start=12.dp,end=12.dp,bottom=24.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            if(dated) dayGroups.forEach { (day,group) ->
                item(key="date:$day",span={ GridItemSpan(maxLineSpan) },contentType="date") { Text(day,Modifier.padding(top=22.dp,bottom=12.dp,start=3.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                items(group,key={ it.key },contentType={ "thumbnail" }) { media -> MediaThumbnail(media,Modifier.aspectRatio(1f),media.key in selected,media.key in favorites,onClick={ onClick(media) },onLongClick={ onSelect(media) }) }
            } else items(items,key={ it.key },contentType={ "thumbnail" }) { media -> MediaThumbnail(media,Modifier.aspectRatio(1f),media.key in selected,media.key in favorites,onClick={ onClick(media) },onLongClick={ onSelect(media) }) }
        }
        if (dated) TimelineScrollHandle(gridState, months)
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
