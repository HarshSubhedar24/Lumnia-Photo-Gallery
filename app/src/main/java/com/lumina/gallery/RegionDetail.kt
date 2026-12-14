package com.lumina.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.*

private data class Tile(val bitmap: Bitmap,val destination: RectF)

/** Decode only the visible source region while zoomed. Rotated/animated formats keep the safe preview. */
@Suppress("DEPRECATION")
@Composable fun RegionDetail(media: Media,scale: Float,offset: Offset,width: Float,height: Float,modifier: Modifier) {
    val resolver=LocalContext.current.contentResolver
    val tile by produceState<Tile?>(null,media.key,scale,offset,width,height) {
        value=null
        if(scale<1.8f || media.mime !in listOf("image/jpeg","image/png","image/webp","image/bmp")) return@produceState
        delay(120)
        value=withContext(Dispatchers.IO) { runCatching {
            val orientation=resolver.openInputStream(media.uri)!!.use { runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) }.getOrDefault(1) }
            if(orientation !in listOf(0,1)) return@runCatching null
            resolver.openInputStream(media.uri)!!.use { input ->
                val decoder=BitmapRegionDecoder.newInstance(input,false) ?: return@use null
                try {
                    val fit=min(width/decoder.width,height/decoder.height)*scale
                    val left=(decoder.width/2f+(-width/2-offset.x)/fit).coerceIn(0f,decoder.width.toFloat())
                    val top=(decoder.height/2f+(-height/2-offset.y)/fit).coerceIn(0f,decoder.height.toFloat())
                    val right=(decoder.width/2f+(width/2-offset.x)/fit).coerceIn(0f,decoder.width.toFloat())
                    val bottom=(decoder.height/2f+(height/2-offset.y)/fit).coerceIn(0f,decoder.height.toFloat())
                    val region=Rect(floor(left).toInt(),floor(top).toInt(),ceil(right).toInt(),ceil(bottom).toInt())
                    if(region.width()<=0 || region.height()<=0) return@use null
                    var sample=1
                    while(region.width()/(sample*2)>width*1.2f || region.height()/(sample*2)>height*1.2f) sample*=2
                    val bitmap=decoder.decodeRegion(region,BitmapFactory.Options().apply { inSampleSize=sample; inPreferredConfig=Bitmap.Config.ARGB_8888 }) ?: return@use null
                    Tile(bitmap,RectF(width/2+offset.x+(region.left-decoder.width/2f)*fit,height/2+offset.y+(region.top-decoder.height/2f)*fit,
                        width/2+offset.x+(region.right-decoder.width/2f)*fit,height/2+offset.y+(region.bottom-decoder.height/2f)*fit))
                } finally { decoder.recycle() }
            }
        }.getOrNull() }
    }
    DisposableEffect(tile) { val current=tile; onDispose { current?.bitmap?.recycle() } }
    Canvas(modifier) { tile?.let { if(!it.bitmap.isRecycled) drawContext.canvas.nativeCanvas.drawBitmap(it.bitmap,null,it.destination,Paint(Paint.FILTER_BITMAP_FLAG)) } }
}
