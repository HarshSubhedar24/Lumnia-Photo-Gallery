package com.lumina.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun EditorScreen(media: Media,onClose: ()->Unit,onSave: (PhotoEdit,Long,Long)->Unit) {
    val context=LocalContext.current
    var edit by remember { mutableStateOf(PhotoEdit()) }
    val history=remember { mutableStateListOf<PhotoEdit>() }
    var before by remember { mutableStateOf(false) }
    var start by remember { mutableFloatStateOf(0f) }; var end by remember { mutableFloatStateOf(media.duration.toFloat()) }
    var previewStart by remember { mutableLongStateOf(0) }; var previewEnd by remember { mutableLongStateOf(media.duration) }
    LaunchedEffect(start,end) { kotlinx.coroutines.delay(300); previewStart=start.toLong(); previewEnd=end.toLong() }
    var dragStart by remember { mutableStateOf<PhotoEdit?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val source by produceState<android.graphics.Bitmap?>(null,media.key) {
        if(!media.video) try { value=MediaOperations.decode(context,media.uri,1600) } catch(e: Exception) { error="This file cannot be edited with the device decoder." }
    }
    val preview by produceState<android.graphics.Bitmap?>(null,source,edit,before) {
        val bitmap=source
        if(bitmap!=null) value=withContext(Dispatchers.Default) { MediaOperations.render(bitmap,(if(before) PhotoEdit() else edit).copy(maxEdge=1600)) }
    }
    DisposableEffect(source) { onDispose { source?.recycle() } }
    DisposableEffect(preview) { val bitmap=preview; onDispose { bitmap?.recycle() } }
    fun update(next: PhotoEdit) { history.add(edit); if(history.size>30) history.removeAt(0); edit=next }
    fun drag(next: PhotoEdit) { if(dragStart==null) dragStart=edit; edit=next }
    fun finishDrag() { dragStart?.let { history.add(it); if(history.size>30) history.removeAt(0) }; dragStart=null }
    val estimate by produceState<Long?>(null,preview,edit.quality,edit.maxEdge) {
        val bitmap=preview ?: return@produceState
        value=withContext(Dispatchers.Default) { runCatching {
            val stream=java.io.ByteArrayOutputStream(); bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,edit.quality,stream)
            val original=maxOf(media.width,media.height).coerceAtLeast(maxOf(bitmap.width,bitmap.height))
            val ratio=minOf(original,edit.maxEdge).toDouble()/minOf(original,1600)
            (stream.size()*ratio*ratio).toLong()
        }.getOrNull() }
    }
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        BackHandler(onBack=onClose)
        Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().systemBarsPadding()) {
            TopAppBar(title={ Text(if(media.video) "Trim video" else "Edit photo") },navigationIcon={ ActionIcon(Icons.Rounded.Close,"Cancel edit",onClick=onClose) },actions={
                if(!media.video) { ActionIcon(Icons.Rounded.Undo,"Undo",history.isNotEmpty()) { edit=history.removeAt(history.lastIndex) }; TextButton(onClick={ update(PhotoEdit()) }) { Text("Reset") } }
            })
            Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black),contentAlignment=Alignment.Center) {
                if(media.video) VideoPlayer(media,true,clipStart=previewStart,clipEnd=previewEnd)
                else preview?.let { Image(it.asImageBitmap(),"Edit preview",Modifier.fillMaxSize()) }
                    ?: if(error==null) CircularProgressIndicator() else Text(error!!,Modifier.padding(24.dp),color=Color.White)
            }
            Column(Modifier.fillMaxWidth().heightIn(max=330.dp).verticalScroll(rememberScrollState()).padding(18.dp)) {
                if(media.video) {
                    Text("${durationLabel(start.toLong())} — ${durationLabel(end.toLong())}",style=MaterialTheme.typography.titleMedium)
                    if(media.duration>0) RangeSlider(value=start..end,onValueChange={ start=it.start; end=it.endInclusive },valueRange=0f..media.duration.toFloat())
                    Text("Playback previews the selected range. Save exports a separate MP4.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={ update(edit.copy(angle=(edit.angle+90)%360)) }) { Icon(Icons.Rounded.RotateRight,null); Text("90°") }
                        FilterChip(edit.enhance,{ update(edit.copy(enhance=!edit.enhance)) },label={ Text("Enhance") },leadingIcon={ Icon(Icons.Rounded.AutoFixHigh,null,Modifier.size(16.dp)) })
                        FilterChip(before,{ before=!before },label={ Text("Before") })
                    }
                    Text("Rotation: ${edit.angle.toInt()}°",style=MaterialTheme.typography.labelMedium)
                    Slider(edit.angle,{ drag(edit.copy(angle=it)) },onValueChangeFinished=::finishDrag,valueRange=-180f..180f)
                    Text("Center crop: ${(edit.crop*100).toInt()}% retained",style=MaterialTheme.typography.labelMedium)
                    Slider(edit.crop,{ drag(edit.copy(crop=it)) },onValueChangeFinished=::finishDrag,valueRange=.25f..1f)
                    Text("JPEG quality: ${edit.quality}",style=MaterialTheme.typography.labelMedium)
                    Slider(edit.quality.toFloat(),{ drag(edit.copy(quality=it.toInt())) },onValueChangeFinished=::finishDrag,valueRange=30f..100f)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Max edge",style=MaterialTheme.typography.labelSmall)
                        listOf(1280,2048,4096).forEach { edge -> TextButton(onClick={ update(edit.copy(maxEdge=edge)) }) { Text("${edge}px",color=if(edit.maxEdge==edge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } }
                    }
                    preview?.let { bitmap ->
                        val original=maxOf(media.width,media.height).coerceAtLeast(maxOf(source?.width ?: 1,source?.height ?: 1))
                        val ratio=minOf(original,edit.maxEdge).toFloat()/minOf(original,1600)
                        Text("Preview: ~${(bitmap.width*ratio).toInt()} × ${(bitmap.height*ratio).toInt()} · estimated ${estimate?.let(::sizeLabel) ?: "…"}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                    }
                    Text("Exports a new JPEG, up to ${edit.maxEdge}px. Source preserved; EXIF/location metadata is omitted. Animated images export one frame.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick={ onSave(edit,start.toLong(),end.toLong()) },enabled=if(media.video) end-start>=1000 else preview!=null && error==null,modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) { Icon(Icons.Rounded.SaveAlt,null); Spacer(Modifier.width(8.dp)); Text("Save a copy") }
            }
        } }
    }
}
