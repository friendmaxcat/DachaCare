package com.dachacare.app.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dachacare.app.data.BedPlanting
import com.dachacare.app.data.CompanionPlanner
import com.dachacare.app.data.Crop
import com.dachacare.app.data.PlotObject
import kotlin.math.max
import kotlin.math.min

// Сдержанная «бумажная» палитра участка: земля, дерево, шифер, стекло, зелень.
object MapPalette {
    val Background = Color(0xFF17201A)
    val GridMinor = Color(0xFF26342B)
    val GridMajor = Color(0xFF32463A)
    val Border = Color(0xFF5A6F5F)
    val Label = Color(0xFFD5E2D5)
    val LabelMuted = Color(0xFF93A897)
    val Timber = Color(0xFF8C6B4B)
    val TimberEdge = Color(0xFF684E36)
    val Soil = Color(0xFF49392B)
    val Furrow = Color(0xFF5F4B38)
    val RoofLeft = Color(0xFF9D6049)
    val RoofRight = Color(0xFFB27056)
    val RoofRidge = Color(0xFFD69A7B)
    val Chimney = Color(0xFF6B625A)
    val Terrace = Color(0xFF6E5945)
    val Glass = Color(0x4A5C8683)
    val GlassFrame = Color(0xFFA7C4BC)
    val Accent = Color(0xFF7CC9A0)
    val Warning = Color(0xFFD9A05B)
    val Shadow = Color(0x660B100D)
}

@Composable
fun PlotCanvas(
    modifier: Modifier = Modifier,
    objects: List<PlotObject>,
    plantings: List<BedPlanting>,
    cropsById: Map<Long, Crop>,
    selectedId: Long?,
    resizeMode: Boolean = false,
    plotWidth: Float,
    plotHeight: Float,
    pxPerMeter: Float,
    zoom: Float,
    panOffset: Offset,
    onSelect: (Long?) -> Unit,
    onMoveObject: (Long, Float, Float) -> Unit,
    onResizeObject: (Long, Float, Float) -> Unit,
    onCameraChange: (Float, Offset) -> Unit,
    onCommitDrag: () -> Unit
) {
    val currentObjects by rememberUpdatedState(objects)
    val currentPx by rememberUpdatedState(pxPerMeter)
    val currentSelected by rememberUpdatedState(selectedId)
    val currentResizeMode by rememberUpdatedState(resizeMode)
    val currentZoom by rememberUpdatedState(zoom)
    val currentPan by rememberUpdatedState(panOffset)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentMove by rememberUpdatedState(onMoveObject)
    val currentResize by rememberUpdatedState(onResizeObject)
    val currentCamera by rememberUpdatedState(onCameraChange)
    val currentCommit by rememberUpdatedState(onCommitDrag)

    Canvas(
        modifier = modifier
            .size((plotWidth * pxPerMeter).dp, (plotHeight * pxPerMeter).dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val s = currentPx
                    val base = s / currentZoom
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val selected = currentSelected
                    val handle = selected?.let { id ->
                        currentObjects.firstOrNull { it.id == id }?.let { obj ->
                            Offset((obj.x + obj.width) * s, (obj.y + obj.height) * s)
                        }
                    }
                    val onHandle = handle != null && (handle - down.position).getDistance() <= 36f
                    val hit = hitTest(down.position, currentObjects, s)

                    var mode = "camera"
                    var dragId: Long? = null
                    when {
                        onHandle && selected != null -> {
                            mode = "resize"
                            dragId = selected
                        }
                        currentResizeMode && selected != null && hit?.id == selected -> {
                            mode = "resize"
                            dragId = selected
                        }
                        hit != null -> {
                            mode = "move"
                            dragId = hit.id
                            currentSelect(hit.id)
                        }
                        else -> currentSelect(null)
                    }

                    var lastCentroid = down.position
                    var lastSpan = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val active = event.changes.filter { it.pressed }
                        if (active.isEmpty()) break
                        if (active.size >= 2) {
                            val pts = active.map { it.position }
                            val centroid = pts.reduce { a, b -> a + b } / pts.size.toFloat()
                            val span = max(1f, (pts[0] - pts[1]).getDistance())
                            if (lastSpan > 0f) {
                                val oldZoom = currentZoom
                                val newZoom = (oldZoom * (span / lastSpan)).coerceIn(0.6f, 2.5f)
                                val ratio = newZoom / oldZoom
                                val canvasW = plotWidth * base * oldZoom
                                val canvasH = plotHeight * base * oldZoom
                                val panDelta = (centroid - lastCentroid) + Offset(
                                    (1f - ratio) * (canvasW / 2f + centroid.x),
                                    (1f - ratio) * (canvasH / 2f + centroid.y)
                                )
                                currentCamera(newZoom, currentPan + panDelta)
                            }
                            lastCentroid = centroid
                            lastSpan = span
                            mode = "camera"
                            active.forEach { it.consume() }
                        } else {
                            val change = active.first()
                            val delta = change.position - change.previousPosition
                            when (mode) {
                                "move" -> {
                                    val id = dragId
                                    if (id != null) currentMove(id, delta.x / s, delta.y / s)
                                }
                                "resize" -> {
                                    val id = dragId
                                    if (id != null) currentResize(id, delta.x / s, delta.y / s)
                                }
                                else -> currentCamera(currentZoom, currentPan + delta)
                            }
                            change.consume()
                        }
                    }
                    currentCommit()
                }
            }
    ) {
        val s = pxPerMeter
        drawBackground(plotWidth, plotHeight, s)
        drawGuides(plotWidth, plotHeight, s)
        for (obj in objects) {
            when (obj.type) {
                PlotObject.TYPE_HOUSE -> drawHouse(obj, s, obj.id == selectedId)
                PlotObject.TYPE_GREENHOUSE -> drawGreenhouse(obj, s, obj.id == selectedId)
                else -> drawBed(
                    obj = obj,
                    s = s,
                    selected = obj.id == selectedId,
                    plantings = plantings.filter { it.bedId == obj.id },
                    cropsById = cropsById
                )
            }
        }
        // Ручка изменения размера выбранного объекта (тянуть пальцем).
        val sel = objects.firstOrNull { it.id == selectedId }
        if (sel != null) {
            val hx = (sel.x + sel.width) * s
            val hy = (sel.y + sel.height) * s
            drawCircle(MapPalette.Background, radius = 15f, center = Offset(hx, hy))
            drawCircle(MapPalette.Accent, radius = 15f, center = Offset(hx, hy), style = Stroke(width = 2.5f))
            drawLine(MapPalette.Accent, Offset(hx - 6f, hy + 6f), Offset(hx + 6f, hy - 6f), strokeWidth = 2f)
            drawLine(MapPalette.Accent, Offset(hx + 1f, hy - 6f), Offset(hx + 6f, hy - 6f), strokeWidth = 2f)
            drawLine(MapPalette.Accent, Offset(hx + 6f, hy - 6f), Offset(hx + 6f, hy - 1f), strokeWidth = 2f)
        }
    }
}

private fun hitTest(pos: Offset, objects: List<PlotObject>, s: Float): PlotObject? =
    objects.asReversed().firstOrNull { obj ->
        pos.x >= obj.x * s && pos.x <= (obj.x + obj.width) * s &&
            pos.y >= obj.y * s && pos.y <= (obj.y + obj.height) * s
    }

private fun DrawScope.drawBackground(widthM: Float, heightM: Float, s: Float) {
    drawRect(MapPalette.Background, size = Size(widthM * s, heightM * s))
    val minor = 0.5f * s
    var x = minor
    while (x < widthM * s) {
        drawLine(MapPalette.GridMinor, Offset(x, 0f), Offset(x, heightM * s), strokeWidth = 1f)
        x += minor
    }
    var y = minor
    while (y < heightM * s) {
        drawLine(MapPalette.GridMinor, Offset(0f, y), Offset(widthM * s, y), strokeWidth = 1f)
        y += minor
    }
    val major = 1f * s
    x = major
    while (x < widthM * s) {
        drawLine(MapPalette.GridMajor, Offset(x, 0f), Offset(x, heightM * s), strokeWidth = 1.2f)
        x += major
    }
    y = major
    while (y < heightM * s) {
        drawLine(MapPalette.GridMajor, Offset(0f, y), Offset(widthM * s, y), strokeWidth = 1.2f)
        y += major
    }
    drawRect(
        color = MapPalette.Border,
        topLeft = Offset(1f, 1f),
        size = Size(widthM * s - 2f, heightM * s - 2f),
        style = Stroke(width = 2f)
    )
}

private fun DrawScope.drawGuides(widthM: Float, heightM: Float, s: Float) {
    var m = 2
    while (m.toFloat() < widthM) {
        drawText("${m} м", Offset(m * s + 4f, 5f), 11.sp, MapPalette.LabelMuted)
        m += 2
    }
    m = 2
    while (m.toFloat() < heightM) {
        drawText("${m}", Offset(5f, m * s + 4f), 11.sp, MapPalette.LabelMuted)
        m += 2
    }
    // Компас: север вверху
    val cx = widthM * s - 22f
    val cy = 26f
    drawLine(MapPalette.LabelMuted, Offset(cx, cy + 18f), Offset(cx, cy - 4f), strokeWidth = 1.4f)
    val arrow = Path().apply {
        moveTo(cx, cy - 10f)
        lineTo(cx - 5f, cy - 2f)
        lineTo(cx + 5f, cy - 2f)
        close()
    }
    drawPath(arrow, MapPalette.Accent)
    drawText("С", Offset(cx - 5f, cy + 20f), 11.sp, MapPalette.Label, FontWeight.Bold)

    // Масштабная линейка внизу слева
    val baseY = heightM * s - 16f
    drawRect(MapPalette.Label, Offset(12f, baseY), Size(s, 3f))
    drawRect(MapPalette.LabelMuted, Offset(12f + s, baseY), Size(s, 3f))
    drawText("0", Offset(10f, baseY - 14f), 10.sp, MapPalette.LabelMuted)
    drawText("1", Offset(12f + s - 3f, baseY - 14f), 10.sp, MapPalette.LabelMuted)
    drawText("2 м", Offset(12f + 2 * s + 3f, baseY - 14f), 10.sp, MapPalette.LabelMuted)
}

private fun DrawScope.drawObjectLabel(obj: PlotObject, s: Float) {
    val dims = "${CompanionPlanner.roundDim(obj.width).toString().replace('.', ',')} × " +
        "${CompanionPlanner.roundDim(obj.height).toString().replace('.', ',')} м"
    val label = "${obj.name}  ·  $dims"
    val x = obj.x * s
    val y = obj.y * s - 18f
    drawText(label, Offset(x, max(3f, y)), 11.sp, MapPalette.Label, FontWeight.Medium, shadow = true)
}

private fun DrawScope.drawSelection(obj: PlotObject, s: Float) {
    val left = obj.x * s
    val top = obj.y * s
    val right = (obj.x + obj.width) * s
    val bottom = (obj.y + obj.height) * s
    drawRect(MapPalette.Accent, Offset(left - 3f, top - 3f), Size(obj.width * s + 6f, obj.height * s + 6f),
        style = Stroke(width = 2.4f))
    val corner = 10f
    val corners = listOf(
        Triple(left - 5f, top - 5f, 1 to 1),
        Triple(right + 5f, top - 5f, -1 to 1),
        Triple(left - 5f, bottom + 5f, 1 to -1),
        Triple(right + 5f, bottom + 5f, -1 to -1)
    )
    for ((cx, cy, dirs) in corners) {
        drawCircle(MapPalette.Accent, radius = 3.5f, center = Offset(cx, cy))
        drawLine(
            MapPalette.Accent,
            Offset(cx, cy),
            Offset(cx + corner * dirs.first, cy),
            strokeWidth = 1.4f
        )
        drawLine(
            MapPalette.Accent,
            Offset(cx, cy),
            Offset(cx, cy + corner * dirs.second),
            strokeWidth = 1.4f
        )
    }
}

private fun DrawScope.drawHouse(obj: PlotObject, s: Float, selected: Boolean) {
    val left = obj.x * s
    val top = obj.y * s
    val w = obj.width * s
    val h = obj.height * s
    val radius = 6f
    drawRoundRect(MapPalette.Shadow, Offset(left + 5f, top + 7f), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
    drawRoundRect(MapPalette.RoofRight, Offset(left, top), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
    // Две половины двускатной крыши с коньком по горизонтали
    val roofTop = Path().apply {
        moveTo(left + radius, top)
        lineTo(left + w - radius, top)
        quadraticBezierTo(left + w, top, left + w, top + radius)
        lineTo(left + w, top + h * 0.5f)
        lineTo(left, top + h * 0.5f)
        lineTo(left, top + radius)
        quadraticBezierTo(left, top, left + radius, top)
        close()
    }
    drawPath(roofTop, MapPalette.RoofLeft)
    drawLine(MapPalette.RoofRidge, Offset(left + 2f, top + h * 0.5f),
        Offset(left + w - 2f, top + h * 0.5f), strokeWidth = 2.5f)
    // Стропильные линии
    val ribs = max(2, (obj.width / 1.0f).toInt())
    for (i in 1 until ribs) {
        val rx = left + w * i / ribs
        drawLine(Color(0x339D6049), Offset(rx, top + 2f), Offset(rx, top + h * 0.5f), strokeWidth = 1f)
        drawLine(Color(0x3370A580), Offset(rx, top + h * 0.5f), Offset(rx, top + h - 2f), strokeWidth = 1f)
    }
    // Труба
    val chX = left + w * 0.72f
    val chY = top + h * 0.16f
    drawRect(MapPalette.Chimney, Offset(chX, chY), Size(min(16f, w * 0.08f), min(14f, h * 0.1f)))
    // Терраса с южной стороны
    val tH = min(18f, h * 0.14f)
    drawRect(MapPalette.Terrace, Offset(left + w * 0.1f, top + h), Size(w * 0.8f, tH))
    for (i in 1..4) {
        val py = top + h + tH * i / 5f
        drawLine(MapPalette.TimberEdge, Offset(left + w * 0.1f, py),
            Offset(left + w * 0.9f, py), strokeWidth = 0.8f)
    }
    drawObjectLabel(obj, s)
    if (selected) drawSelection(obj, s)
}

private fun DrawScope.drawGreenhouse(obj: PlotObject, s: Float, selected: Boolean) {
    val left = obj.x * s
    val top = obj.y * s
    val w = obj.width * s
    val h = obj.height * s
    val radius = 10f
    drawRoundRect(MapPalette.Shadow, Offset(left + 5f, top + 6f), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
    drawRoundRect(MapPalette.Glass, Offset(left, top), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
    // Внутренние грядки теплицы
    val innerTop = top + h * 0.16f
    val innerH = h * 0.64f
    val rows = 3
    for (r in 0 until rows) {
        val ry = innerTop + (innerH / rows) * r + 3f
        drawRoundRect(
            MapPalette.Soil,
            Offset(left + w * 0.08f, ry),
            Size(w * 0.84f, innerH / rows - 6f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f)
        )
        drawLine(MapPalette.Furrow,
            Offset(left + w * 0.1f, ry + (innerH / rows - 6f) / 2f),
            Offset(left + w * 0.9f, ry + (innerH / rows - 6f) / 2f),
            strokeWidth = 0.8f)
    }
    // Рёбра каркаса
    val frames = max(3, (obj.width / 0.8f).toInt())
    for (i in 0..frames) {
        val fx = left + w * i / frames
        drawLine(MapPalette.GlassFrame.copy(alpha = 0.65f), Offset(fx, top + 2f),
            Offset(fx, top + h - 2f), strokeWidth = 1.2f)
    }
    drawLine(MapPalette.GlassFrame, Offset(left + 2f, top + h * 0.5f),
        Offset(left + w - 2f, top + h * 0.5f), strokeWidth = 1.6f)
    drawRoundRect(MapPalette.GlassFrame.copy(alpha = 0.9f), Offset(left, top), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
        style = Stroke(width = 2.4f))
    // Дверь на южной стороне
    val doorW = min(26f, w * 0.16f)
    drawRect(MapPalette.Background, Offset(left + w / 2f - doorW / 2f, top + h - 3f),
        Size(doorW, 6f))
    drawObjectLabel(obj, s)
    if (selected) drawSelection(obj, s)
}

private fun DrawScope.drawBed(
    obj: PlotObject,
    s: Float,
    selected: Boolean,
    plantings: List<BedPlanting>,
    cropsById: Map<Long, Crop>
) {
    val left = obj.x * s
    val top = obj.y * s
    val w = obj.width * s
    val h = obj.height * s
    val inset = min(5f, h * 0.12f)
    drawRoundRect(MapPalette.Shadow, Offset(left + 4f, top + 5f), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
    drawRoundRect(MapPalette.Timber, Offset(left, top), Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
    drawRoundRect(MapPalette.TimberEdge, Offset(left + 1f, top + 1f), Size(w - 2f, h - 2f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f), style = Stroke(width = 1f))
    drawRoundRect(MapPalette.Soil, Offset(left + inset, top + inset),
        Size(w - 2 * inset, h - 2 * inset),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f))
    // Борозды
    val furrows = max(2, min(6, (obj.height / 0.24f).toInt()))
    for (i in 1 until furrows) {
        val fy = top + inset + (h - 2 * inset) * i / furrows
        drawLine(MapPalette.Furrow, Offset(left + inset + 2f, fy),
            Offset(left + w - inset - 2f, fy), strokeWidth = 1f)
    }

    val conflictIds = mutableSetOf<Long>()
    for (i in plantings.indices) {
        val a = cropsById[plantings[i].cropId]?.name ?: continue
        for (j in i + 1 until plantings.size) {
            val b = cropsById[plantings[j].cropId]?.name ?: continue
            if (CompanionPlanner.conflictBetween(a, b) != null) {
                conflictIds.add(plantings[i].id)
                conflictIds.add(plantings[j].id)
            }
        }
    }

    for (p in plantings) {
        val crop = cropsById[p.cropId] ?: continue
        val cx = left + p.x * s
        val cy = top + p.y * s
        val r = (p.radius * s).coerceIn(4f, 20f)
        val color = plantColor(crop)
        if (p.id in conflictIds) {
            drawCircle(MapPalette.Warning, radius = r + 3f, center = Offset(cx, cy),
                style = Stroke(width = 1.6f))
        }
        // Розетка листьев: 4 лепестка + сердечко
        for (k in 0 until 4) {
            val angle = k * (Math.PI.toFloat() / 2f) + 0.4f
            val ox = kotlin.math.cos(angle) * r * 0.55f
            val oy = kotlin.math.sin(angle) * r * 0.55f
            drawCircle(
                color = color.copy(alpha = 0.92f),
                radius = r * 0.55f,
                center = Offset(cx + ox, cy + oy)
            )
        }
        drawCircle(color, radius = r * 0.62f, center = Offset(cx, cy))
        drawCircle(Color(0xFFDCE8C9), radius = max(1.2f, r * 0.18f), center = Offset(cx, cy))
    }

    // Подписи культур на грядке (не перегружаем мелкие грядки)
    val names = plantings.mapNotNull { cropsById[it.cropId]?.name }.distinct()
    if (names.isNotEmpty() && h >= 48f && names.size <= 3) {
        val text = names.joinToString(" · ")
        drawText(text, Offset(left + 6f, top + h - 14f), 10.sp, MapPalette.Label, shadow = true)
    }
    drawObjectLabel(obj, s)
    if (selected) drawSelection(obj, s)
}

private fun plantColor(crop: Crop): Color = when {
    crop.category == "flower" -> Color(0xFFC89B8A)
    CompanionPlanner.familyOf(crop.name) == "solanaceae" -> Color(0xFF7EAA6A)
    CompanionPlanner.familyOf(crop.name) == "brassica" -> Color(0xFF8FBE7C)
    CompanionPlanner.familyOf(crop.name) == "allium" -> Color(0xFF9CB88A)
    CompanionPlanner.familyOf(crop.name) == "apiaceae" -> Color(0xFFAAC985)
    CompanionPlanner.familyOf(crop.name) == "cucurbitaceae" -> Color(0xFF6FA36B)
    CompanionPlanner.familyOf(crop.name) == "legumes" -> Color(0xFF88BC90)
    else -> Color(0xFF97C28B)
}

private fun DrawScope.drawText(
    text: String,
    topLeft: Offset,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    shadow: Boolean = false
) {
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            isAntiAlias = true
            this.color = android.graphics.Color.argb(
                (color.alpha * 255).toInt(),
                (color.red * 255).toInt(),
                (color.green * 255).toInt(),
                (color.blue * 255).toInt()
            )
            textSize = size.toPx()
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT,
                if (weight == FontWeight.Bold || weight == FontWeight.SemiBold || weight == FontWeight.Medium)
                    android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            if (shadow) {
                setShadowLayer(3f, 0f, 1f, android.graphics.Color.argb(190, 8, 12, 9))
            }
        }
        canvas.nativeCanvas.drawText(text, topLeft.x, topLeft.y + size.toPx(), paint)
    }
}
