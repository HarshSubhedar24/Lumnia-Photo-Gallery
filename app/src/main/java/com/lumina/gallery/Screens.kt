package com.lumina.gallery

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.Coil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable fun OnboardingScreen(onRequest: ()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),verticalArrangement=Arrangement.Center) {
        BrandMark(Modifier.size(98.dp)); Spacer(Modifier.height(30.dp))
        Text("A little light.\nA lifetime of memories.",style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Text("Welcome to Lumina",style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Your photos and videos, beautifully at home. Browse, organize and edit on your device, with no account or cloud upload.",style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(30.dp))
        listOf(Icons.Rounded.PhotoLibrary to "Choose full or selected photo and video access",Icons.Rounded.WifiOff to "Works offline. Your library stays on your phone.",Icons.Rounded.Security to "Originals stay safe when you edit and export.").forEach { (icon,label) ->
            Row(Modifier.padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) { Icon(icon,null,tint=MaterialTheme.colorScheme.primary); Text(label,style=MaterialTheme.typography.bodyMedium) }
        }
        Spacer(Modifier.height(24.dp)); Button(onClick=onRequest,modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)) { Text("Choose media access") }
        Spacer(Modifier.height(10.dp)); Text("You can change access anytime in Android Settings.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal sealed interface AlbumTarget {
    enum class BuiltIn(val title: String) : AlbumTarget {
        FAVORITES("Favorites"), CAMERA("Camera"), SCREENSHOTS("Screenshots"), VIDEOS("Videos")
    }
    data class Virtual(val id: Long) : AlbumTarget
    data class Folder(val key: String, val title: String) : AlbumTarget
}

@Composable internal fun AlbumsScreen(
    media: List<Media>, camera: List<Media>, screenshots: List<Media>, albums: List<Album>, favorites: Set<String>,
    onOpen: (AlbumTarget) -> Unit, onOptions: (AlbumTarget) -> Unit, onCreate: () -> Unit,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val folders=remember(media) { media.groupBy { "${it.volume}:${it.folder}" }.toSortedMap() }
    LazyVerticalGrid(GridCells.Adaptive(155.dp),state=gridState,contentPadding=PaddingValues(18.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item(span={ GridItemSpan(maxLineSpan) }) { Text("Made for your memories",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=6.dp)) }
        item { AlbumCard(AlbumTarget.BuiltIn.FAVORITES, media.filter { it.key in favorites }, Icons.Rounded.Favorite, onOpen, onOptions) }
        item { AlbumCard(AlbumTarget.BuiltIn.CAMERA, camera, Icons.Rounded.PhotoCamera, onOpen, onOptions) }
        item { AlbumCard(AlbumTarget.BuiltIn.SCREENSHOTS, screenshots, Icons.Rounded.Screenshot, onOpen, onOptions) }
        item { AlbumCard(AlbumTarget.BuiltIn.VIDEOS, media.filter { it.video }, Icons.Rounded.PlayCircle, onOpen, onOptions) }
        if (albums.any { it.pinned }) {
            item(span={ GridItemSpan(maxLineSpan) }) { SectionLabel("PINNED ALBUMS") }
            items(albums.filter { it.pinned },key={ "album:${it.id}" }) { album ->
                val members = media.filter { it.key in album.keys }
                AlbumCard(AlbumTarget.Virtual(album.id), album.name, members, Icons.Rounded.CollectionsBookmark,
                    onOpen, onOptions, cover = members.firstOrNull { it.key == album.coverKey })
            }
        }
        item(span={ GridItemSpan(maxLineSpan) }) { SectionLabel("YOUR ALBUMS") }
        items(albums.filterNot { it.pinned },key={ "album:${it.id}" }) { album ->
            val members = media.filter { it.key in album.keys }
            AlbumCard(AlbumTarget.Virtual(album.id), album.name, members, Icons.Rounded.CollectionsBookmark,
                onOpen, onOptions, cover = members.firstOrNull { it.key == album.coverKey })
        }
        item { Surface(onClick=onCreate,shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth().height(150.dp)) {
            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Icon(Icons.Rounded.Add,"Create album",tint=MaterialTheme.colorScheme.primary); Spacer(Modifier.height(8.dp)); Text("New album") }
        } }
        item(span={ GridItemSpan(maxLineSpan) }) { SectionLabel("ON THIS DEVICE") }
        items(folders.entries.toList(),key={ "folder:${it.key}" }) { (key,items) ->
            val title = items.first().folder.trimEnd('/').substringAfterLast('/').ifEmpty { "Other" }
            AlbumCard(AlbumTarget.Folder(key, title), title, items, Icons.Rounded.Folder, onOpen, onOptions)
        }
    }
}
@Composable private fun AlbumCard(
    target: AlbumTarget.BuiltIn, items: List<Media>, icon: androidx.compose.ui.graphics.vector.ImageVector,
    onOpen: (AlbumTarget) -> Unit, onOptions: (AlbumTarget) -> Unit,
) = AlbumCard(target, target.title, items, icon, onOpen, onOptions)

@Composable private fun AlbumCard(
    target: AlbumTarget, title: String, items: List<Media>, icon: androidx.compose.ui.graphics.vector.ImageVector,
    onOpen: (AlbumTarget) -> Unit, onOptions: (AlbumTarget) -> Unit, cover: Media? = null,
) {
    Column(Modifier.combinedClickable(
        onClick = { onOpen(target) }, onClickLabel = "Open album",
        onLongClick = { onOptions(target) }, onLongClickLabel = "Show album options",
        role = androidx.compose.ui.semantics.Role.Button,
    )) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.18f).background(MaterialTheme.colorScheme.surfaceContainer,RoundedCornerShape(18.dp))) {
            if(items.isNotEmpty()) MediaThumbnail(cover ?: items.first(), Modifier.fillMaxSize())
            else Icon(icon,null,Modifier.align(Alignment.Center).size(36.dp),tint=MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(9.dp)); Text(title,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("${items.size} items",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun SectionLabel(text: String) { Text(text,Modifier.padding(top=14.dp,bottom=2.dp),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable fun SettingsScreen(state: LibraryState,hasAccess: Boolean,fullAccess: Boolean,onRequestAccess: ()->Unit,canManageMedia: Boolean,onMediaManagement: ()->Unit,onTrash: ()->Unit,onHidden: (String)->Unit,columns: Int,onColumns: (Int)->Unit,onNotice: (String?)->Unit,onAppLock: (Boolean)->Unit) {
    val context=LocalContext.current; val app=LuminaApplication.instance
    val prefs=app.preferences; val scope=rememberCoroutineScope(); val theme=LocalThemeChoice.current
    var themeDialog by remember { mutableStateOf(false) }
    var hiddenDialog by remember { mutableStateOf(false) }
    var cacheDialog by remember { mutableStateOf(false) }
    var slideshowDialog by remember { mutableStateOf(false) }
    var cacheMb by remember { mutableIntStateOf(prefs.getInt("cache_mb",256)) }
    var slideSeconds by remember { mutableIntStateOf(prefs.getInt("slide_seconds",5)) }
    var loop by remember { mutableStateOf(prefs.getBoolean("slide_loop",true)) }
    var reduced by remember { mutableStateOf(prefs.getBoolean("reduce_motion",false)) }
    var appLock by remember { mutableStateOf(prefs.getBoolean("app_lock",false)) }
    DisposableEffect(Unit) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key -> if(key=="app_lock") appLock=prefs.getBoolean("app_lock",false) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LazyColumn(contentPadding=PaddingValues(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item { Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha=.13f),Pink.copy(alpha=.07f))),RoundedCornerShape(24.dp)).padding(22.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)) {
            BrandMark(Modifier.size(62.dp)); Column { Text("Lumina",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold); Text("Space for what matters.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium); Text("LOCAL EDITION · 0.1",Modifier.padding(top=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary) }
        } }
        item { SectionLabel("LIBRARY & PRIVACY") }
        item { SettingRow(Icons.Rounded.DeleteOutline,"Trash","${state.trash.size} recoverable items",onClick=onTrash) }
        item { SettingRow(Icons.Rounded.VisibilityOff,"Hidden folders","${state.hidden.size} hidden · display preference only",onClick={ hiddenDialog=true }) }
        item { SettingRow(Icons.Rounded.Fingerprint,"App lock","Use fingerprint or device screen lock",trailing={ Switch(appLock,onAppLock) },onClick={ onAppLock(!appLock) }) }
        item { SettingRow(Icons.Rounded.PermMedia,"Media access",if(fullAccess) "Full photo and video access" else if(hasAccess) "Limited access" else "No access",onClick=onRequestAccess) }
        item {
            SettingRow(Icons.Rounded.ManageAccounts, "Media management",
                if (canManageMedia && fullAccess) "Lumina confirms trash, restore and delete"
                else if (canManageMedia) "Android may confirm changes with limited media access"
                else "Allow Lumina to confirm shared-file changes. Android confirms by default.",
                onClick = onMediaManagement)
        }
        item { TextButton(onClick={ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:${context.packageName}"))) }) { Text("Open Android app settings") } }
        item { SectionLabel("MAKE IT YOURS") }
        item { SettingRow(Icons.Rounded.Palette,"Appearance",theme.value,onClick={ themeDialog=true }) }
        item { SettingRow(Icons.Rounded.GridView,"Photo grid","$columns columns",trailing={ Row { listOf(2,3,4,5).forEach { n -> TextButton(onClick={ onColumns(n) },contentPadding=PaddingValues(4.dp),modifier=Modifier.widthIn(min=36.dp)) { Text(n.toString(),color=if(columns==n) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } } } },onClick={ onColumns(if(columns==5) 2 else columns+1) }) }
        item { SettingRow(Icons.Rounded.Slideshow,"Slideshow","$slideSeconds seconds per photo",onClick={ slideshowDialog=true }) }
        item { SettingRow(Icons.Rounded.Animation,"Reduce animations","Disable thumbnail crossfades",trailing={ Switch(reduced,{ reduced=it; prefs.edit().putBoolean("reduce_motion",it).apply(); Coil.setImageLoader(app.newImageLoader()) }) },onClick={ reduced=!reduced; prefs.edit().putBoolean("reduce_motion",reduced).apply(); Coil.setImageLoader(app.newImageLoader()) }) }
        item { SectionLabel("STORAGE") }
        item { SettingRow(Icons.Rounded.Storage,"Thumbnail cache","$cacheMb MB limit",onClick={ cacheDialog=true }) }
        item { SettingRow(Icons.Rounded.CleaningServices,"Clear thumbnail cache","Keeps originals, albums and private files",onClick={ scope.launch { withContext(Dispatchers.IO) { Coil.imageLoader(context).diskCache?.clear(); Coil.imageLoader(context).memoryCache?.clear() }; onNotice("Thumbnail cache cleared") } }) }
        item { SectionLabel("DESIGNED TO STAY LOCAL") }
        item { Text("Lumina has no Internet permission, ads, analytics, or required account. Cloud backup, shared galleries and AI grouping are not included in this local edition.\n\nVault files are excluded from Android backup. Export important private files before uninstalling Lumina or changing your device security.\n\nEdits save new JPEG copies without source EXIF/location metadata. Animated image edits produce a still image. RAW and video playback depend on device decoders.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=12.dp)) }
    }
    if(themeDialog) AlertDialog(onDismissRequest={ themeDialog=false },title={ Text("Appearance") },text={ Column { listOf("System","Light","Dark").forEach { value -> Row(Modifier.fillMaxWidth().clickable { theme.value=value; prefs.edit().putString("theme",value).apply(); themeDialog=false },verticalAlignment=Alignment.CenterVertically) { RadioButton(theme.value==value,{ theme.value=value; prefs.edit().putString("theme",value).apply(); themeDialog=false }); Text(value) } } } },confirmButton={})
    if(hiddenDialog) AlertDialog(onDismissRequest={ hiddenDialog=false },title={ Text("Hidden folders") },text={ Column(Modifier.verticalScroll(rememberScrollState())) { if(state.hidden.isEmpty()) Text("No hidden folders. Open a photo's menu to hide its folder."); state.hidden.forEach { folder -> TextButton(onClick={ onHidden(folder) }) { Text("Show ${folder.substringAfter(':')}") } } } },confirmButton={ TextButton(onClick={ hiddenDialog=false }) { Text("Done") } })
    if(cacheDialog) AlertDialog(onDismissRequest={ cacheDialog=false },title={ Text("Thumbnail cache limit") },text={ Column { listOf(64,128,256,512).forEach { mb -> TextButton(onClick={
        cacheMb=mb; prefs.edit().putInt("cache_mb",mb).apply()
        val loader=Coil.imageLoader(context); loader.diskCache?.clear(); loader.shutdown(); Coil.setImageLoader(app.newImageLoader()); cacheDialog=false
    }) { Text("$mb MB") } } } },confirmButton={})
    if(slideshowDialog) AlertDialog(onDismissRequest={ slideshowDialog=false },title={ Text("Slideshow") },text={ Column { Text("$slideSeconds seconds per photo"); Slider(slideSeconds.toFloat(),{ slideSeconds=it.toInt() },valueRange=2f..30f,steps=27); Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(loop,{ loop=it }); Text("Loop at the end") } } },confirmButton={ TextButton(onClick={ prefs.edit().putInt("slide_seconds",slideSeconds).putBoolean("slide_loop",loop).apply(); slideshowDialog=false }) { Text("Save") } })
}

@Composable fun TextInputDialog(title: String,label: String,initial: String,allowEmpty: Boolean = false,onDismiss: ()->Unit,onSave: (String)->Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest=onDismiss,title={ Text(title,maxLines=2) },text={ OutlinedTextField(text,{ if(it.length<=500) text=it },label={ Text(label) },singleLine=true) },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } },confirmButton={ TextButton(onClick={ onSave(text.trim()) },enabled=allowEmpty || text.isNotBlank()) { Text("Save") } })
}

@Composable fun FilterDialog(
    order: Order, kind: Kind, start: String, end: String, onDismiss: () -> Unit,
    search: Boolean = false, folderFilter: String = "", minSize: String = "", maxSize: String = "",
    onSave: (Order, Kind, String, String, String, String, String) -> Unit
) {
    var sort by remember { mutableStateOf(order) }; var type by remember { mutableStateOf(kind) }
    var from by remember { mutableStateOf(start) }; var until by remember { mutableStateOf(end) }
    fun valid(s: String): Boolean = s.isBlank() || runCatching { SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).apply { isLenient=false }.parse(s)!=null && Regex("\\d{4}-\\d{2}-\\d{2}").matches(s) }.getOrDefault(false)
    val datesValid=valid(from) && valid(until) && (from.isBlank() || until.isBlank() || from<=until)
    var folder by remember { mutableStateOf(folderFilter) }
    var minimum by remember { mutableStateOf(minSize) }
    var maximum by remember { mutableStateOf(maxSize) }
    val min = minimum.trim().toLongOrNull()
    val max = maximum.trim().toLongOrNull()
    val minimumValid = minimum.isBlank() || min != null && min in 0..(Long.MAX_VALUE / MB)
    val maximumValid = maximum.isBlank() || max != null && max in 0..(Long.MAX_VALUE / MB) && (min == null || max >= min)
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Sort & filter") },text={ Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("SORT BY",style=MaterialTheme.typography.labelSmall)
        Order.entries.forEach { o -> Row(Modifier.fillMaxWidth().clickable { sort=o },verticalAlignment=Alignment.CenterVertically) { RadioButton(sort==o,{ sort=o }); Text(o.label) } }
        Row(Modifier.horizontalScroll(rememberScrollState())) { Kind.entries.forEach { k -> TextButton(onClick={ type=k }) { Text(k.label,color=if(type==k) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } } }
        OutlinedTextField(from,{ from=it },label={ Text("From YYYY-MM-DD (optional)") },singleLine=true,isError=!valid(from))
        Spacer(Modifier.height(8.dp)); OutlinedTextField(until,{ until=it },label={ Text("To YYYY-MM-DD (optional)") },singleLine=true,isError=!datesValid)
        if (search) {
            OutlinedTextField(folder, { folder = it }, label = { Text("Folder name or path") }, singleLine = true)
            OutlinedTextField(minimum, { minimum = it }, label = { Text("Minimum size (MB)") }, singleLine = true, isError = !minimumValid)
            OutlinedTextField(maximum, { maximum = it }, label = { Text("Maximum size (MB)") }, singleLine = true, isError = !maximumValid)
        }
        TextButton(onClick={ from=""; until=""; type=Kind.ALL; sort=Order.NEWEST; folder=""; minimum=""; maximum="" }) { Text("Reset filters") }
    } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } },confirmButton={ TextButton(
        onClick={ onSave(sort,type,from,until,folder.trim(),minimum.trim(),maximum.trim()) },
        enabled=datesValid && minimumValid && maximumValid
    ) { Text("Apply") } })
}
