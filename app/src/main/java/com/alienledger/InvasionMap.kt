package com.alienledger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.roundToInt

private const val LAND = 0xFF16191D.toInt() // assets/invasion_map.json의 land와 같은 색
private const val INK = 0xFF1B1B1B.toInt()
private const val YELLOW = 0xFFFFD43B.toInt()

private val KOREA = LatLng(36.4, 127.8)
private const val KOREA_ZOOM = 5.6
private const val STREET_ZOOM = 15.5

/** 한 번에 그리는 UFO 수. 이보다 순위가 낮으면 불빛만 보이고, 고르면 UFO가 나온다. */
private const val MAX_UFOS = 60

/**
 * 구역마다 불빛이 있고 그 위에 UFO가 떠 있는 지도. 불빛과 UFO는 넓이가 금액에 비례한다.
 * 가까운 구역은 UFO 하나로 합쳐 보이고, 누르거나 확대하면 갈라진다.
 *
 * @param fitKey 이 값이 바뀔 때만 모든 구역이 보이게 화면을 맞춘다. (기록을 고칠 때마다 지도가 튀지 않게)
 */
@Composable
fun InvasionMap(zones: List<Zone>, selectedId: Long?, fitKey: Any, onSelect: (Long?) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val density = ctx.resources.displayMetrics.density
    val mapView = remember { createMapView(ctx) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var zoom by remember { mutableDoubleStateOf(KOREA_ZOOM) }
    var shown by remember { mutableStateOf(emptyList<Swarm>()) } // 지금 떠 있는 UFO
    val onSelectNow by rememberUpdatedState(onSelect)

    fun fly(m: MapLibreMap, to: CameraPosition) {
        zoom = rounded(to.zoom) // 도착할 때의 모습으로 먼저 갈라 놓고 다가간다
        m.animateCamera(CameraUpdateFactory.newCameraPosition(to), 700)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(mapView, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer) // 이미 지나간 ON_START, ON_RESUME도 순서대로 불러준다
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.addOnCameraIdleListener { zoom = rounded(m.cameraPosition.zoom) }
            m.addOnMapClickListener { at ->
                fun Feature.zoneId() = getStringProperty("id").toLong()
                val p = m.projection.toScreenLocation(at)
                val slop = 14 * density
                val area = RectF(p.x - slop, p.y - slop, p.x + slop, p.y + slop)
                val swarm = m.queryRenderedFeatures(p, "zone-ufo").firstOrNull()
                    ?.let { hit -> shown.firstOrNull { it.id == hit.zoneId() } }
                if (swarm != null && swarm.zones.size > 1) fly(m, mapView.cameraFor(m, swarm.zones, STREET_ZOOM + 1))
                else onSelectNow(swarm?.id ?: m.queryRenderedFeatures(area, "zone-spot").firstOrNull()?.zoneId())
                true
            }
            m.setStyle(Style.Builder().fromUri("asset://invasion_map.json")) { style = it }
            map = m
        }
    }

    LaunchedEffect(style, zones) {
        val max = zones.firstOrNull()?.total ?: 0
        val lights = zones.map { zone -> zone.place.toFeature(zone.id).apply { addNumberProperty("heat", heat(zone.total, max)) } }
        style?.getSourceAs<GeoJsonSource>("zones")?.setGeoJson(FeatureCollection.fromFeatures(lights))
    }

    LaunchedEffect(style, fitKey) {
        val m = map ?: return@LaunchedEffect
        if (style == null || zones.isEmpty()) return@LaunchedEffect
        val camera = mapView.cameraFor(m, zones, STREET_ZOOM)
        zoom = rounded(camera.zoom)
        m.moveCamera(CameraUpdateFactory.newCameraPosition(camera))
    }

    LaunchedEffect(style, selectedId) {
        val m = map ?: return@LaunchedEffect
        val place = zones.firstOrNull { it.id == selectedId }?.place ?: return@LaunchedEffect
        val zoomIn = maxOf(m.cameraPosition.zoom, STREET_ZOOM)
        fly(m, CameraPosition.Builder(m.cameraPosition).target(place.toLatLng()).zoom(zoomIn).build())
    }

    val picture = remember {
        BitmapFactory.decodeResource(ctx.resources, R.drawable.alien_ufo, BitmapFactory.Options().apply { inSampleSize = 2 })
    }
    val drawn = remember { mutableListOf<Set<Ufo>>() } // 지도에 올려둔 그림
    // 위에서 카메라를 옮긴 다음에 그려야 한다. 먼저 그리면 옛 배율로 묶인 UFO가 잠깐 비친다
    LaunchedEffect(style, zones, zoom, selectedId) {
        val s = style ?: return@LaunchedEffect
        val swarms = swarms(zones, zoom)
        val max = swarms.firstOrNull()?.total ?: 0
        val ufos = swarms.mapIndexedNotNull { rank, swarm ->
            val selected = swarm.zones.any { it.id == selectedId }
            if (rank >= MAX_UFOS && !selected) return@mapIndexedNotNull null
            swarm to Ufo(shortWon(swarm.total), swarm.zones.size, maxOf(40, (92 * heat(swarm.total, max)).roundToInt()), selected)
        }
        val looks = ufos.map { it.second }.toSet()
        (looks - drawn.flatten().toSet()).forEach { s.addImage(it.toString(), it.draw(picture, density)) }
        val features = ufos.map { (swarm, ufo) ->
            swarm.place.toFeature(swarm.id).apply {
                addStringProperty("icon", ufo.toString())
                // 클수록 위에 그린다. 금액표는 UFO 아래에 달려 있어서, 북쪽 것을 위에 그려야 남쪽 UFO에 가리지 않는다
                addNumberProperty("order", if (ufo.selected) 90.0 else swarm.place.lat)
            }
        }
        s.getSourceAs<GeoJsonSource>("swarms")?.setGeoJson(FeatureCollection.fromFeatures(features))
        shown = swarms
        // 안 쓰는 그림은 지운다. 바로 전 것은 지도가 아직 그리고 있을 수 있어서 한 번 더 남겨둔다
        if (looks != drawn.lastOrNull()) drawn += looks
        if (drawn.size > 2) (drawn.removeAt(0) - drawn.flatten().toSet()).forEach { s.removeImage(it.toString()) }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

/** 손가락으로 조금 움직일 때마다 UFO를 다시 묶지 않게 배율을 0.1 단위로 끊는다. */
private fun rounded(zoom: Double) = (zoom * 10).roundToInt() / 10.0

private fun Place.toLatLng() = LatLng(lat, lon)

private fun Place.toFeature(id: Long): Feature =
    Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply { addStringProperty("id", id.toString()) }

/** zones가 모두 보이는 카메라. UFO가 자리 위로 솟아 있어서 위쪽을 넉넉히 비운다. */
private fun MapView.cameraFor(m: MapLibreMap, zones: List<Zone>, maxZoom: Double): CameraPosition {
    val points = zones.map { it.place.toLatLng() }
    val density = resources.displayMetrics.density
    val side = minOf(56 * density, width * 0.2f).toInt()
    val pad = intArrayOf(side, minOf(130 * density, height * 0.4f).toInt(), side, minOf(32 * density, height * 0.1f).toInt())
    val fit = if (points.size == 1) null else m.getCameraForLatLngBounds(LatLngBounds.Builder().includes(points).build(), pad)
    val camera = fit ?: CameraPosition.Builder().target(points.first()).zoom(maxZoom).build()
    return CameraPosition.Builder(camera).zoom(camera.zoom.coerceAtMost(maxZoom)).build()
}

private fun createMapView(c: Context): MapView {
    MapLibre.getInstance(c)
    val options = MapLibreMapOptions.createFromAttributes(c)
        .camera(CameraPosition.Builder().target(KOREA).zoom(KOREA_ZOOM).build())
        .foregroundLoadColor(LAND)
        .rotateGesturesEnabled(false)
        .tiltGesturesEnabled(false)
        .compassEnabled(false)
        .logoEnabled(false)
        .attributionEnabled(false) // 출처는 InvasionMapScreen이 글자로 적는다
    return MapView(c, options).apply { onCreate(null) }
}

/**
 * UFO 표식의 생김새. 지도에 올리는 그림의 이름으로도 쓴다.
 * 같은 이름으로 그림을 바꿔 끼우면 지도가 옛 그림(옛 금액)을 계속 보여줄 때가 있어서, 생김새가 다르면 이름도 달라야 한다.
 */
private data class Ufo(val money: String, val places: Int, val widthDp: Int, val selected: Boolean)

/** UFO 아래에 금액표를 단 표식. 금액표의 뾰족한 끝이 결제한 자리다. 여러 곳을 합쳤으면 몇 곳인지도 적는다. */
private fun Ufo.draw(picture: Bitmap, density: Float): Bitmap {
    val note = if (places > 1) "${places}곳" else null
    val dp = density * if (selected) 1.15f else 1f
    val ufoW = widthDp * dp
    val ufoH = ufoW * picture.height / picture.width
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * dp
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        color = if (selected) YELLOW else INK
    }
    val line = 1.5f * dp
    val pillW = text.measureText(money) + 16 * dp
    val pillH = (if (note == null) 22 else 35) * dp
    val pillTop = ufoH * 0.8f // 불꽃 끝에 살짝 겹친다
    val w = maxOf(ufoW, pillW) + line * 2
    val h = pillTop + pillH + 7 * dp + line

    val out = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val cx = w / 2
    canvas.drawBitmap(picture, null, RectF(cx - ufoW / 2, 0f, cx + ufoW / 2, ufoH), Paint(Paint.FILTER_BITMAP_FLAG))

    val pill = Path().apply {
        addRoundRect(RectF(cx - pillW / 2, pillTop, cx + pillW / 2, pillTop + pillH), 7 * dp, 7 * dp, Path.Direction.CW)
        val tip = Path().apply {
            moveTo(cx - 6 * dp, pillTop + pillH - line)
            lineTo(cx, h - line)
            lineTo(cx + 6 * dp, pillTop + pillH - line)
            close()
        }
        op(tip, Path.Op.UNION)
    }
    canvas.drawPath(pill, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (selected) INK else YELLOW })
    canvas.drawPath(pill, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = line
        color = if (selected) YELLOW else INK
    })
    fun write(s: String, centerY: Float) = canvas.drawText(s, cx, centerY - (text.ascent() + text.descent()) / 2, text)
    write(money, pillTop + 11 * dp)
    if (note != null) {
        text.textSize = 11 * dp
        text.typeface = Typeface.DEFAULT
        write(note, pillTop + 25 * dp)
    }
    return out
}
