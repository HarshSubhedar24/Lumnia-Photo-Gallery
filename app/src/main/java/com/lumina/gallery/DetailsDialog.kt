package com.lumina.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable fun DetailsDialog(media: Media,tags: String,onDismiss: ()->Unit,onTag: ()->Unit,onRestore: (()->Unit)? = null) {
    val context=LocalContext.current
    val exif by produceState<Map<String,String>>(emptyMap(),media.key) {
        if(!media.video && !media.vault) value=withContext(Dispatchers.IO) { runCatching {
            context.contentResolver.openInputStream(media.uri)!!.use { stream ->
                val reader=ExifInterface(stream)
                mapOf("Camera" to listOfNotNull(reader.getAttribute(ExifInterface.TAG_MAKE),reader.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" "),
                    "Aperture" to reader.getAttribute(ExifInterface.TAG_F_NUMBER).orEmpty(),"Exposure" to reader.getAttribute(ExifInterface.TAG_EXPOSURE_TIME).orEmpty(),
                    "ISO" to reader.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY).orEmpty(),"Focal length" to reader.getAttribute(ExifInterface.TAG_FOCAL_LENGTH).orEmpty(),
                    "Captured (EXIF)" to reader.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).orEmpty())
            }
        }.getOrDefault(emptyMap()) }
    }
    fun date(value: Long) = if(value>0) DateFormat.getDateTimeInstance().format(Date(value)) else "Unavailable"
    val fields=listOf("File" to media.name,"Type" to media.mime,"Dimensions" to if(media.width>0) "${media.width} × ${media.height}" else "Unavailable", "Size" to if(media.size>0) sizeLabel(media.size) else "Unavailable", "Capture / added date" to date(media.date), "Modified date" to date(media.modified)) +
        (if(media.video) listOf("Duration" to durationLabel(media.duration)) else emptyList()) +
        (if(media.expires>0) listOf("Android trash expiry" to date(media.expires)) else emptyList()) +
        (if(!media.vault) listOf("Folder" to media.folder.ifEmpty { "Unavailable" },"Volume" to media.volume,"Tags" to tags.ifEmpty { "None" },"Location" to "Not requested") else listOf("Storage" to "Encrypted app-private vault")) + exif.toList()
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Media details") },text={ Column(Modifier.verticalScroll(rememberScrollState())) {
        fields.forEach { (name,value) -> Text(name,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary); Text(value.ifBlank { "Unavailable" },style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(bottom=14.dp)) }
    } },dismissButton={ if(!media.vault) TextButton(onClick=onTag) { Text("Edit tags") } },confirmButton={ Row { if(onRestore!=null) TextButton(onClick=onRestore) { Text("Restore") }; TextButton(onClick=onDismiss) { Text("Done") } } })
}
