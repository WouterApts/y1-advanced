package y1.advanced.app.ui.training

import y1.advanced.app.data.Cover
import y1.advanced.app.data.CoverArt
import y1.advanced.app.data.CoverPhotos
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Training
import y1.advanced.app.data.coverOf
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.SceneCamera
import y1.advanced.app.ui.components.ScenePoint
import y1.advanced.app.ui.components.sceneRect
import y1.advanced.app.ui.components.sceneWall
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.coverScene
import y1.advanced.app.ui.theme.shotCourt
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal const val CoverAspect = 6f / 5f

internal object CoverBitmaps {
    private val cache = LruCache<String, ImageBitmap>(12)

    fun cached(key: String): ImageBitmap? = cache.get(key)
    fun forget(key: String) { cache.remove(key) }

    suspend fun load(context: Context, cover: Cover): ImageBitmap? {
        val key = cover.key ?: return null
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                // Decode at half size: the collection is 1122 px wide, and a card is about 480 px.
                val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                when (cover) {
                    is Cover.Art -> BitmapFactory.decodeResource(context.resources, cover.art.res, options)
                    is Cover.Photo -> BitmapFactory.decodeFile(CoverPhotos.file(context, cover).path, options)
                    Cover.Court -> null
                }?.also { it.prepareToDraw() }?.asImageBitmap()
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }
}

/** A training's picture: one from the collection, a photo the user picked, or the court drawing. */
@Composable
internal fun TrainingCoverImage(cover: String?, sport: Sport, modifier: Modifier = Modifier) {
    val shown = remember(cover) { coverOf(cover) }
    val key = shown.key
    if (key == null) {
        CourtCover(sport, modifier)
        return
    }
    val context = LocalContext.current
    // Null while loading. Missing when the picture cannot be read.
    val image by produceState<Any?>(CoverBitmaps.cached(key), key) {
        value = CoverBitmaps.load(context, shown) ?: Missing
    }
    when (val loaded = image) {
        is ImageBitmap -> {
            val art = (shown as? Cover.Art)?.art
            Image(loaded, null, modifier, alignment = art?.alignment ?: Alignment.Center,
                contentScale = art?.contentScale ?: ContentScale.Crop)
        }
        Missing -> CourtCover(sport, modifier)
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}

private object Missing

@Composable
internal fun CourtCover(sport: Sport, modifier: Modifier = Modifier) {
    val court = sport.shotCourt()
    val scene = MaterialTheme.colorScheme.coverScene(sport)
    val padel = sport == Sport.Padel
    val pickleball = sport == Sport.Pickleball
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val camera = if (padel) {
            SceneCamera(ScenePoint(6.2f, -6.5f, 4.2f), ScenePoint(-.8f, 9.8f), 1.48f * h, Offset(w * .5f, h * .67f))
        } else if (pickleball) {
            val k = 2 * PickleballCourt.half / (2 * PadelCourt.half)
            SceneCamera(ScenePoint(6.2f * k, -6.5f * k, 4.2f * k), ScenePoint(-.8f * k, 9.8f * k), 1.48f * h,
                Offset(w * .5f, h * .67f))
        } else {
            SceneCamera(ScenePoint(6.8f, -7.2f, 4.6f), ScenePoint(-.8f, 11.2f), 1.48f * h, Offset(w * .5f, h * .67f))
        }
        val farHill = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * .26f)
            cubicTo(w * .18f, h * .15f, w * .38f, h * .18f, w * .62f, h * .35f)
            cubicTo(w * .76f, h * .43f, w * .90f, h * .42f, w, h * .44f)
            lineTo(w, h)
            close()
        }
        val nearHill = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * .35f)
            cubicTo(w * .14f, h * .28f, w * .28f, h * .31f, w * .48f, h * .44f)
            cubicTo(w * .64f, h * .52f, w * .82f, h * .46f, w, h * .47f)
            lineTo(w, h)
            close()
        }
        val apron: Path?
        val surface: Path?
        val service: Path?
        val lines: List<Path>
        val glassWalls: List<Path>
        val netY: Float
        val post: Float
        val postHeight: Float
        val centreHeight: Float
        if (pickleball) {
            val half = PickleballCourt.half
            val length = 2f * half
            val near = -2.35f
            val side = PickleballCourt.halfWidth
            val kitchen = PickleballCourt.kitchen
            val lw = .11f
            apron = camera.path(sceneRect(-side - 2f, -6.7f, side + 10.7f, length + 2.3f))
            surface = camera.path(sceneRect(-side, near, side, length))
            service = camera.path(sceneRect(-side, half - kitchen, side, half + kitchen))
            lines = listOf(
                sceneRect(-side, length - lw, side, length),
                sceneRect(-side, near, -side + lw, length),
                sceneRect(side - lw, near, side, length),
                sceneRect(-side, half - kitchen, side, half - kitchen + lw),
                sceneRect(-side, half + kitchen - lw, side, half + kitchen),
                sceneRect(-lw / 2f, near, lw / 2f, half - kitchen),
                sceneRect(-lw / 2f, half + kitchen, lw / 2f, length)
            ).mapNotNull(camera::path)
            glassWalls = emptyList()
            netY = half
            post = PickleballCourt.netReach
            postHeight = PickleballCourt.netPost
            centreHeight = PickleballCourt.netCentre
        } else if (padel) {
            val half = PadelCourt.half
            val length = 2f * half
            val near = -3.5f
            val side = PadelCourt.halfWidth
            val serv = PadelCourt.service
            val past = PadelCourt.centreLinePast
            val glass = PadelCourt.glassHeight
            val lw = .16f
            apron = camera.path(sceneRect(-side - 3f, -10f, side + 16f, length + 3.5f))
            surface = camera.path(sceneRect(-side, near, side, length))
            service = camera.path(sceneRect(-side, half - serv, side, half + serv))
            lines = listOf(
                sceneRect(-side, length - lw, side, length),
                sceneRect(-side, near, -side + lw, length),
                sceneRect(side - lw, near, side, length),
                sceneRect(-side, half - serv, side, half - serv + lw),
                sceneRect(-side, half + serv - lw, side, half + serv),
                sceneRect(-lw / 2f, half - serv - past, lw / 2f, half + serv + past)
            ).mapNotNull(camera::path)
            glassWalls = listOf(
                sceneWall(-side, length, side, length, glass),
                sceneWall(-side, length, -side, length - 2f, glass),
                sceneWall(-side, length - 2f, -side, length - 4f, glass),
                sceneWall(side, length, side, length - 2f, glass),
                sceneWall(side, length - 2f, side, length - 4f, glass)
            ).mapNotNull(camera::path)
            netY = half
            post = side
            postHeight = PadelCourt.netPost
            centreHeight = PadelCourt.netCentre
        } else {
            val length = 2 * TennisCourt.half
            val half = TennisCourt.half
            val near = -3.5f
            val doubles = TennisCourt.halfWidth
            val singles = TennisCourt.singlesHalfWidth
            val serv = TennisCourt.service
            val lw = .16f
            val bw = .21f
            apron = camera.path(sceneRect(-doubles - 3.6f, -10f, doubles + 16f, length + 4.5f))
            surface = camera.path(sceneRect(-doubles, near, doubles, length))
            service = camera.path(sceneRect(-singles, half - serv, singles, half + serv))
            lines = listOf(
                sceneRect(-doubles, length - bw, doubles, length),
                sceneRect(-doubles, near, -doubles + lw, length),
                sceneRect(doubles - lw, near, doubles, length),
                sceneRect(-singles, near, -singles + lw, length),
                sceneRect(singles - lw, near, singles, length),
                sceneRect(-singles, half - serv, singles, half - serv + lw),
                sceneRect(-singles, half + serv - lw, singles, half + serv),
                sceneRect(-lw / 2f, half - serv, lw / 2f, half + serv),
                sceneRect(-lw / 2f, length - bw - .30f, lw / 2f, length - bw)
            ).mapNotNull(camera::path)
            glassWalls = emptyList()
            netY = half
            post = doubles + TennisCourt.postOutside
            postHeight = TennisCourt.netPost
            centreHeight = TennisCourt.netCentre
        }
        val cord = (0..24).map { i ->
            val x = -post + 2f * post * i / 24f
            ScenePoint(x, netY, centreHeight + (postHeight - centreHeight) * abs(x) / post)
        }
        val netMesh = camera.path(cord + listOf(ScenePoint(post, netY), ScenePoint(-post, netY)))
        val netTape = camera.path(cord + cord.reversed().map { ScenePoint(it.x, it.y, it.z - .12f) })
        val posts = if (padel) emptyList() else listOf(-post, post).mapNotNull { px ->
            val bottom = camera.project(ScenePoint(px, netY, 0f))
            val top = camera.project(ScenePoint(px, netY, postHeight))
            if (bottom != null && top != null) bottom to top else null
        }
        val scaleStroke = (w / 184f) * 1.1f
        val glassStroke = Stroke(scaleStroke)
        val glassFill = court.glass.copy(alpha = .32f)
        val glassEdge = court.glass.copy(alpha = .92f)
        val netColor = Ink.copy(alpha = .56f)
        val postColor = Ink.copy(alpha = .90f)
        onDrawBehind {
            clipRect {
                drawRect(scene.sky)
                drawPath(farHill, scene.farHill)
                drawPath(nearHill, scene.nearHill)
                apron?.let { drawPath(it, court.deep) }
                surface?.let { drawPath(it, court.surface) }
                service?.let { drawPath(it, court.service) }
                lines.forEach { drawPath(it, court.line) }
                glassWalls.forEach { wall ->
                    drawPath(wall, glassFill)
                    drawPath(wall, glassEdge, style = glassStroke)
                }
                netMesh?.let { drawPath(it, netColor) }
                netTape?.let { drawPath(it, court.line) }
                posts.forEach { (from, to) -> drawLine(postColor, from, to, scaleStroke * 1.15f) }
            }
        }
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CoverSheet(training: Training, sport: Sport, dismiss: () -> Unit, choose: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importing = true
            failed = false
            scope.launch {
                val key = CoverPhotos.import(context, uri)
                importing = false
                if (key != null) choose(key) else failed = true
            }
        }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text("Cover", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Caption(training.name)
            Spacer(Modifier.height(16.dp))
            CoverGrid(training.cover, sport, importing, choose = choose,
                upload = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            if (failed) {
                Text("This photo can't be opened", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium,
                    color = colors.error)
            }
        }
    }
}

@Composable
private fun CoverGrid(current: String?, sport: Sport, importing: Boolean, upload: () -> Unit, choose: (String?) -> Unit) {
    val shown = coverOf(current)
    val options = buildList {
        if (shown is Cover.Photo) add(shown)
        CoverArt.entries.sortedBy { it.sport != sport }.forEach { add(Cover.Art(it)) }
        add(Cover.Court)
    }
    // Null is the upload tile.
    val tiles: List<Cover?> = listOf(null) + options
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { option ->
                    if (option == null) UploadTile(importing, upload, Modifier.weight(1f))
                    else CoverTile(option, option == shown, sport, { choose(option.key) }, Modifier.weight(1f))
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CoverTile(cover: Cover, selected: Boolean, sport: Sport, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.aspectRatio(CoverAspect)
        .then(if (selected) Modifier.border(2.5.dp, colors.primary, MaterialTheme.shapes.medium) else Modifier)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = cover.label }
        .padding(4.dp)) {
        TrainingCoverImage(cover.key, sport, Modifier.matchParentSize().clip(MaterialTheme.shapes.small))
        if (selected) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = colors.onPrimary)
            }
        }
    }
}

@Composable
private fun UploadTile(importing: Boolean, upload: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val edge = colors.outline
    Box(modifier.aspectRatio(CoverAspect).padding(4.dp).clip(MaterialTheme.shapes.small).background(colors.surface)
        .drawBehind {
            val stroke = 1.5.dp.toPx()
            drawRoundRect(edge, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke),
                CornerRadius(12.dp.toPx()),
                style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }
        .clickable(enabled = !importing, role = Role.Button, onClick = upload),
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (importing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            else Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(26.dp), tint = colors.onSurface)
            Text("Upload photo", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
        }
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 360)
@Composable private fun CoverGridPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CoverGrid(CoverArt.ForehandWoman.key, Sport.Tennis, importing = false, upload = {}, choose = {})
        CourtCover(Sport.Padel, Modifier.width(184.dp).aspectRatio(CoverAspect))
    }
} }
