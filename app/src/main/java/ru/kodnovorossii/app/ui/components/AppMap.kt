package ru.kodnovorossii.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AColor
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import ru.kodnovorossii.app.ui.theme.LocalDark
import java.util.concurrent.Executors
import kotlin.math.*

data class GeoPoint(val latitude: Double, val longitude: Double)
data class MapPin(
    val id: Int, val lat: Double, val lng: Double, val color: Int, val title: String,
    val subtitle: String = "", val order: Int? = null, val dim: Boolean = false,
)
data class MapShape(val points: List<GeoPoint>, val color: Int, val title: String = "", val onClick: (() -> Unit)? = null)

private data class WorldPoint(val x: Double, val y: Double)
private data class TileBounds(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int) {
    fun contains(x: Int, y: Int) = x in minX..maxX && y in minY..maxY
}
private data class TileKey(val z: Int, val x: Int, val y: Int)
private data class PinHit(val center: PointF, val radius: Float, val pins: List<MapPin>)

private fun valid(lat: Double, lng: Double): Boolean =
    lat.isFinite() && lng.isFinite() && lat in -85.05112878..85.05112878 && lng in -180.0..180.0 &&
        (lat != 0.0 || lng != 0.0)

/** Web Mercator, normalized to the whole world. No WebView and no network calls. */
private fun project(lat: Double, lng: Double): WorldPoint {
    val r = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
    return WorldPoint((lng + 180.0) / 360.0, (1.0 - asinh(tan(r)) / Math.PI) / 2.0)
}
private fun unproject(x: Double, y: Double): GeoPoint =
    GeoPoint(Math.toDegrees(atan(sinh(Math.PI * (1.0 - 2.0 * y.coerceIn(0.0, 1.0))))),
        x.coerceIn(0.0, 1.0) * 360.0 - 180.0)

/**
 * Native tiled map. Source imagery is prepared from the bundled OSM vector tiles.
 * Bitmap cache is bounded by bytes; tile decoding happens on workers rather than the UI thread.
 * An overview bitmap is always underneath the detailed tiles.
 */
private class NativeOfflineMap(context: Context) : View(context) {
    private val dp = context.resources.displayMetrics.density
    private val sp = context.resources.displayMetrics.scaledDensity
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val tiles = object : LruCache<TileKey, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: TileKey, value: Bitmap): Int = value.byteCount
    }
    private val requested = mutableSetOf<TileKey>()
    private val missing = mutableSetOf<TileKey>()
    private val levels: Map<Int, TileBounds> = runCatching {
        val root = JSONObject(context.assets.open("map/raster/index.json").bufferedReader().use { it.readText() })
            .getJSONObject("levels")
        root.keys().asSequence().associate { k ->
            val t = root.getJSONObject(k)
            k.toInt() to TileBounds(t.getInt("minX"), t.getInt("maxX"), t.getInt("minY"), t.getInt("maxY"))
        }
    }.getOrDefault(emptyMap())
    private val overviewMeta = runCatching {
        JSONObject(context.assets.open("map/overview.json").bufferedReader().use { it.readText() })
    }.getOrNull()
    private val overview: Bitmap? = runCatching {
        context.assets.open("map/overview.webp").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
        }
    }.getOrNull()
    private val overviewBounds = levels[12]
    private val darkFilter = ColorMatrixColorFilter(floatArrayOf(
        .48f, 0f, 0f, 0f, 12f,
        0f, .52f, 0f, 0f, 18f,
        0f, 0f, .59f, 0f, 29f,
        0f, 0f, 0f, 1f, 0f
    ))
    private var camera = project(48.008, 37.804)
    private var zoomLevel = 11.8
    private var dark = false
    private var pins = emptyList<MapPin>()
    private var shapes = emptyList<MapShape>()
    private var line = emptyList<GeoPoint>()
    private var lineColor = AColor.rgb(34, 96, 180)
    private var me: GeoPoint? = null
    private var cluster = true
    private var pick: ((GeoPoint) -> Unit)? = null
    private var onPin: (MapPin) -> Unit = {}
    private var onCluster: (List<MapPin>) -> Unit = {}
    private var lastCenter: GeoPoint? = null
    private var lastCenterRequest = Int.MIN_VALUE
    private var lastZoom = -1.0
    private var lastFitKey: List<GeoPoint>? = null
    private var pendingFit: List<GeoPoint>? = null
    private var drawnPins = emptyList<PinHit>()

    private fun worldSize() = 256.0 * 2.0.pow(zoomLevel)
    private fun screen(w: WorldPoint): PointF {
        val size = worldSize()
        return PointF(((w.x - camera.x) * size + width / 2.0).toFloat(),
            ((w.y - camera.y) * size + height / 2.0).toFloat())
    }
    private fun at(x: Float, y: Float): WorldPoint {
        val s = worldSize()
        return WorldPoint(camera.x + (x - width / 2.0) / s, camera.y + (y - height / 2.0) / s)
    }
    private fun constrain(w: WorldPoint) = WorldPoint(w.x.coerceIn(0.0, 1.0), w.y.coerceIn(0.0, 1.0))
    private fun reposition(w: WorldPoint) { camera = constrain(w); invalidate() }
    fun zoomBy(delta: Double, x: Float = width / 2f, y: Float = height / 2f) {
        val anchor = at(x, y)
        zoomLevel = (zoomLevel + delta).coerceIn(9.0, 18.0)
        val s = worldSize()
        reposition(WorldPoint(anchor.x - (x - width / 2.0) / s, anchor.y - (y - height / 2.0) / s))
    }

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val f = detector.scaleFactor.toDouble()
            if (f.isFinite() && f > 0) zoomBy(log2(f), detector.focusX, detector.focusY)
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (!pinch.isInProgress) {
                val s = worldSize()
                reposition(WorldPoint(camera.x + dx / s, camera.y + dy / s))
            }
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            zoomBy(1.0, e.x, e.y); return true
        }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            performClick()
            pick?.let { cb ->
                val point = at(e.x, e.y)
                cb(unproject(point.x, point.y)); return true
            }
            val hit = drawnPins.asReversed().firstOrNull {
                hypot((it.center.x - e.x).toDouble(), (it.center.y - e.y).toDouble()) <= it.radius + 6 * dp
            }
            if (hit != null) {
                if (hit.pins.size == 1) onPin(hit.pins.first()) else onCluster(hit.pins)
                return true
            }
            val polygon = shapes.asReversed().firstOrNull { shape ->
                val pts = shape.points.filter { valid(it.latitude, it.longitude) }.map { screen(project(it.latitude, it.longitude)) }
                insidePolygon(e.x, e.y, pts)
            }
            polygon?.onClick?.invoke()
            return true
        }
    })

    init {
        isClickable = true
        contentDescription = "Офлайн-карта OpenStreetMap. Перетаскивайте карту, масштабируйте двумя пальцами."
    }

    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN)
            parent?.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
            parent?.requestDisallowInterceptTouchEvent(false)
        return true
    }

    private fun insidePolygon(x: Float, y: Float, points: List<PointF>): Boolean {
        if (points.size < 3) return false
        var inside = false
        var j = points.lastIndex
        for (i in points.indices) {
            val a = points[i]; val b = points[j]
            if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }

    private fun fitTo(points: List<GeoPoint>, suggested: Double) {
        if (points.isEmpty()) return
        if (width <= 0 || height <= 0) { pendingFit = points; return }
        val coords = points.map { project(it.latitude, it.longitude) }
        val x0 = coords.minOf { it.x }; val x1 = coords.maxOf { it.x }
        val y0 = coords.minOf { it.y }; val y1 = coords.maxOf { it.y }
        camera = constrain(WorldPoint((x0 + x1) / 2, (y0 + y1) / 2))
        val availW = (width - 100 * dp).coerceAtLeast(width * .50f)
        val availH = (height - 150 * dp).coerceAtLeast(height * .50f)
        val target = min(availW / (x1 - x0).coerceAtLeast(.000001),
            availH / (y1 - y0).coerceAtLeast(.000001))
        zoomLevel = if (coords.size == 1) suggested.coerceIn(9.0, 16.0) else log2(target / 256.0).coerceIn(9.0, 15.0)
        invalidate()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        pendingFit?.let { points -> pendingFit = null; fitTo(points, lastZoom.takeIf { it > 0 } ?: 13.0) }
    }

    fun setData(pins: List<MapPin>, shapes: List<MapShape>, line: List<GeoPoint>,
                color: Int, me: GeoPoint?, cluster: Boolean, dark: Boolean, center: GeoPoint?,
                zoom: Double, fit: Boolean, centerRequest: Int, onPin: (MapPin) -> Unit,
                onCluster: (List<MapPin>) -> Unit, onPick: ((GeoPoint) -> Unit)?) {
        this.pins = pins.filter { valid(it.lat, it.lng) }
        this.shapes = shapes
        this.line = line.filter { valid(it.latitude, it.longitude) }
        this.lineColor = color
        this.me = me?.takeIf { valid(it.latitude, it.longitude) }
        this.cluster = cluster
        this.dark = dark
        this.onPin = onPin
        this.onCluster = onCluster
        this.pick = onPick
        val usableCenter = center?.takeIf { valid(it.latitude, it.longitude) }
        val key = this.pins.map { GeoPoint(it.lat,it.lng) } + this.line
        if (usableCenter != null && (lastCenter != usableCenter || lastCenterRequest != centerRequest || lastZoom != zoom)) {
            pendingFit = null
            camera = project(usableCenter.latitude, usableCenter.longitude)
            zoomLevel = zoom.coerceIn(9.0,18.0)
        } else if (usableCenter == null && fit && (lastFitKey != key || lastCenterRequest != centerRequest) && key.isNotEmpty()) {
            fitTo(key, zoom)
        }
        lastFitKey = if (fit) key else null
        lastCenter = usableCenter
        lastCenterRequest = centerRequest
        lastZoom = zoom
        invalidate()
    }

    private fun getTile(key: TileKey): Bitmap? {
        tiles.get(key)?.let { return it }
        if (key in missing || key in requested || levels[key.z]?.contains(key.x, key.y) != true) return null
        requested.add(key)
        loader.execute {
            val bitmap = runCatching {
                context.assets.open("map/raster/${key.z}/${key.x}/${key.y}.webp").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            post {
                requested.remove(key)
                if (bitmap == null) missing.add(key) else tiles.put(key, bitmap)
                invalidate()
            }
        }
        return null
    }

    private fun drawOverview(canvas: AndroidCanvas) {
        val image = overview ?: return
        val m = overviewMeta ?: return
        val bound = overviewBounds ?: return
        val n = 2.0.pow(m.getInt("zoom"))
        val a = screen(WorldPoint(bound.minX / n, bound.minY / n))
        val b = screen(WorldPoint((bound.maxX + 1) / n, (bound.maxY + 1) / n))
        paint.colorFilter = if (dark) darkFilter else null
        canvas.drawBitmap(image, null, RectF(a.x,a.y,b.x,b.y), paint)
        paint.colorFilter = null
    }

    private fun drawTiles(canvas: AndroidCanvas): Boolean {
        val z = floor(zoomLevel).toInt().coerceIn(10,14)
        val bounds = levels[z] ?: return false
        val n = 2.0.pow(z)
        val a = at(0f,0f); val b = at(width.toFloat(),height.toFloat())
        val minX = max(floor(a.x*n).toInt(),bounds.minX); val maxX = min(floor(b.x*n).toInt(),bounds.maxX)
        val minY = max(floor(a.y*n).toInt(),bounds.minY); val maxY = min(floor(b.y*n).toInt(),bounds.maxY)
        if (minX > maxX || minY > maxY) return false
        paint.colorFilter = if (dark) darkFilter else null
        for (x in minX..maxX) for (y in minY..maxY) {
            val bitmap = getTile(TileKey(z,x,y)) ?: continue
            val p = screen(WorldPoint(x/n,y/n)); val q = screen(WorldPoint((x+1)/n,(y+1)/n))
            canvas.drawBitmap(bitmap, null, RectF(p.x,p.y,q.x+.5f,q.y+.5f), paint)
        }
        paint.colorFilter = null
        return true
    }

    private fun drawLine(canvas: AndroidCanvas, points: List<GeoPoint>, color: Int, close: Boolean = false) {
        val validPoints = points.filter { valid(it.latitude,it.longitude) }
        if (validPoints.size < 2) return
        val path = Path()
        validPoints.forEachIndexed { index, point ->
            val p = screen(project(point.latitude,point.longitude))
            if (index == 0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
        }
        if (close) {
            path.close()
            paint.style = Paint.Style.FILL
            paint.color = (color and 0x00ffffff) or 0x44000000
            canvas.drawPath(path,paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (close) 2 * dp else 6 * dp
        paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        paint.color = if (close) color else AColor.WHITE
        canvas.drawPath(path,paint)
        if (!close) {
            paint.strokeWidth = 3.5f * dp
            paint.color = if (dark && color == AColor.rgb(23,25,31)) AColor.rgb(128,170,211) else color
            canvas.drawPath(path,paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawLabel(canvas: AndroidCanvas, label: String, p: PointF) {
        if (p.x < -90*dp || p.x > width+90*dp || p.y < -20*dp || p.y > height+20*dp) return
        textPaint.textSize = 12f * sp
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = 3 * dp
        textPaint.color = if (dark) AColor.rgb(25,40,58) else AColor.WHITE
        canvas.drawText(label,p.x,p.y,textPaint)
        textPaint.style = Paint.Style.FILL
        textPaint.color = if (dark) AColor.rgb(223,238,251) else AColor.rgb(41,58,77)
        canvas.drawText(label,p.x,p.y,textPaint)
    }

    private fun drawPins(canvas: AndroidCanvas) {
        val cell = 54 * dp
        val map = linkedMapOf<Pair<Int,Int>, MutableList<Pair<MapPin,PointF>>>()
        pins.forEachIndexed { index,pin ->
            val p = screen(project(pin.lat,pin.lng))
            if (p.x in -40*dp..width+40*dp && p.y in -40*dp..height+40*dp) {
                val key = if (cluster) floor(p.x/cell).toInt() to floor(p.y/cell).toInt() else index to 0
                map.getOrPut(key) { mutableListOf() }.add(pin to p)
            }
        }
        drawnPins = map.values.map { group ->
            val p = PointF((group.sumOf { it.second.x.toDouble() }/group.size).toFloat(),
                (group.sumOf { it.second.y.toDouble() }/group.size).toFloat())
            val r = (if (group.size>1) 17f else 13f) * dp
            val sample = group.first().first
            paint.style = Paint.Style.FILL
            paint.color = 0x33000f22
            canvas.drawCircle(p.x,p.y+2*dp,r+2*dp,paint)
            paint.color = AColor.WHITE
            canvas.drawCircle(p.x,p.y,r+2*dp,paint)
            paint.color = if (sample.dim) AColor.GRAY else sample.color or 0xff000000.toInt()
            canvas.drawCircle(p.x,p.y,r,paint)
            val label = if(group.size>1) group.size.toString() else sample.order?.toString()
            if (label == null) {
                paint.color = AColor.WHITE; canvas.drawCircle(p.x,p.y,4*dp,paint)
            } else {
                textPaint.color=AColor.WHITE; textPaint.style=Paint.Style.FILL; textPaint.textSize=12*sp
                canvas.drawText(label,p.x,p.y-(textPaint.ascent()+textPaint.descent())/2,textPaint)
            }
            PinHit(p,r,group.map { it.first })
        }
    }

    override fun onDraw(canvas: AndroidCanvas) {
        super.onDraw(canvas)
        canvas.drawColor(if (dark) AColor.rgb(19,34,51) else AColor.rgb(224,233,238))
        drawOverview(canvas)
        val hasCoverage = drawTiles(canvas)
        if (!hasCoverage) {
            paint.color = if (dark) 0xff2b4157.toInt() else 0xffc7d7e1.toInt()
            paint.strokeWidth = dp
            val grid = 88 * dp
            var x = 0f; while (x < width) { canvas.drawLine(x,0f,x,height.toFloat(),paint); x += grid }
            var y = 0f; while (y < height) { canvas.drawLine(0f,y,width.toFloat(),y,paint); y += grid }
        }
        // Existing map labels — independently rendered, even when hardware WebGL is unavailable.
        if (zoomLevel < 14.8) {
            listOf(
                "Донецк" to GeoPoint(48.008,37.804), "Макеевка" to GeoPoint(48.047,37.967),
                "Горловка" to GeoPoint(48.310,38.061), "Мариуполь" to GeoPoint(47.099,37.540),
                "Новоазовск" to GeoPoint(47.112,38.080), "Седово" to GeoPoint(47.074,38.155)
            ).forEach { (label, point) -> drawLabel(canvas,label,screen(project(point.latitude,point.longitude))) }
        }
        shapes.forEach { drawLine(canvas,it.points,it.color,true) }
        drawLine(canvas,line,lineColor)
        drawPins(canvas)
        me?.let { point ->
            val p = screen(project(point.latitude,point.longitude))
            paint.style=Paint.Style.FILL; paint.color=0x304c9eff
            canvas.drawCircle(p.x,p.y,22*dp,paint)
            paint.color=AColor.WHITE; canvas.drawCircle(p.x,p.y,10*dp,paint)
            paint.color=0xff2684ff.toInt(); canvas.drawCircle(p.x,p.y,7*dp,paint)
            drawLabel(canvas,"Вы здесь",PointF(p.x,p.y-17*dp))
        }
        if (!hasCoverage) {
            val label = if (levels.isEmpty()) "Нет детальных тайлов" else "Вне области офлайн-карты"
            drawLabel(canvas,label,PointF(width/2f,height*.68f))
        }
    }

    companion object {
        private val loader = Executors.newFixedThreadPool(2)
    }
}

/** All callers (catalog, place, routes, company picker) share the same native implementation. */
@Composable
fun AppMap(
    pins: List<MapPin>,
    modifier: Modifier = Modifier,
    cluster: Boolean = true,
    center: GeoPoint? = null,
    zoom: Double = 12.0,
    fit: Boolean = false,
    polyline: List<GeoPoint>? = null,
    polylineColor: Int = AColor.rgb(23,25,31),
    shapes: List<MapShape> = emptyList(),
    me: GeoPoint? = null,
    onPin: (MapPin) -> Unit = {},
    onClusterList: (List<MapPin>) -> Unit = {},
    onPick: ((GeoPoint) -> Unit)? = null,
    centerRequest: Int = 0,
) {
    val context = LocalContext.current
    val isDark = LocalDark.current
    val uriHandler = LocalUriHandler.current
    val view = remember(context) { NativeOfflineMap(context) }
    Box(modifier) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(), update = {
            it.setData(pins,shapes,polyline.orEmpty(),polylineColor,me,cluster,isDark,center,zoom,fit,
                centerRequest,onPin,onClusterList,onPick)
        })
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp,bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SmallFloatingActionButton(onClick = { view.zoomBy(1.0) }, containerColor = MaterialTheme.colorScheme.surface) { Icon(Icons.Filled.Add,"Приблизить") }
            SmallFloatingActionButton(onClick = { view.zoomBy(-1.0) }, containerColor = MaterialTheme.colorScheme.surface) { Icon(Icons.Filled.Remove,"Отдалить") }
        }
        Surface(modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clickable { runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") } }, color = MaterialTheme.colorScheme.surface.copy(alpha=.92f),
            shape = RoundedCornerShape(5.dp)) {
            Text("© OpenStreetMap", modifier = Modifier.padding(horizontal=5.dp,vertical=2.dp), style = MaterialTheme.typography.labelSmall)
        }
    }
}
