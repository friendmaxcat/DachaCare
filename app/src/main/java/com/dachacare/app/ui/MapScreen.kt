package com.dachacare.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.BedPlanting
import com.dachacare.app.data.CompanionPlan
import com.dachacare.app.data.CompanionPlanner
import com.dachacare.app.data.Crop
import com.dachacare.app.data.PlotObject
import com.dachacare.app.ui.components.EmptyState
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.components.SectionHeader
import com.dachacare.app.ui.theme.NightBackground
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.SoftError
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.ui.theme.WarmGold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun MapScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val dbMutex = remember { Mutex() }
    var objects by remember { mutableStateOf(emptyList<PlotObject>()) }
    var plantings by remember { mutableStateOf(emptyList<BedPlanting>()) }
    var crops by remember { mutableStateOf(emptyList<Crop>()) }
    var plotW by remember { mutableStateOf(container.prefs.plotWidth) }
    var plotH by remember { mutableStateOf(container.prefs.plotHeight) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var pickerOpen by remember { mutableStateOf(false) }
    var globalPickerOpen by remember { mutableStateOf(false) }
    var globalSelected by remember { mutableStateOf(emptySet<Long>()) }
    var resizeMode by remember { mutableStateOf(false) }
    var sizeDialog by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<CompanionPlan?>(null) }
    var planning by remember { mutableStateOf(false) }
    var planError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val loadedObjects = withContext(Dispatchers.IO) { container.db.getPlotObjects() }
        objects = loadedObjects
        plantings = withContext(Dispatchers.IO) { container.db.getAllBedPlantings() }
        crops = withContext(Dispatchers.IO) { container.db.getAllCrops() }
    }

    val cropsById = remember(crops) { crops.associateBy { it.id } }
    val selected = objects.firstOrNull { it.id == selectedId }

    fun saveObjects(list: List<PlotObject>) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock { list.forEach { container.db.savePlotObject(it) } }
        }
    }

    fun addObject(type: String) {
        val index = objects.count { it.type == type }
        val default = PlotObject.defaultFor(type, 1f, 1f, index)
        val x = when (type) {
            PlotObject.TYPE_HOUSE -> 1f
            PlotObject.TYPE_GREENHOUSE -> max(1f, plotW - default.width - 1f)
            else -> 1f + (index % 4) * (default.width + 0.5f)
        }
        val y = when (type) {
            PlotObject.TYPE_HOUSE -> 1f
            PlotObject.TYPE_GREENHOUSE -> 1f
            else -> max(1f, plotH - default.height - 0.8f - (index / 4) * (default.height + 0.4f))
        }
        val obj = default.copy(
            x = min(x, max(0.5f, plotW - default.width - 0.5f)),
            y = min(y, max(0.5f, plotH - default.height - 0.5f)),
            width = min(default.width, max(1f, plotW - 1f)),
            height = min(default.height, max(0.8f, plotH - 1f))
        )
        scope.launch(Dispatchers.IO) {
            val id = dbMutex.withLock { container.db.savePlotObject(obj) }
            withContext(Dispatchers.Main) {
                objects = objects + obj.copy(id = id)
                selectedId = id
                plan = null
            }
        }
    }

    fun updateSelected(updatedRaw: PlotObject) {
        val updated = updatedRaw.copy(
            x = updatedRaw.x.coerceIn(0.2f, max(0.2f, plotW - updatedRaw.width - 0.2f)),
            y = updatedRaw.y.coerceIn(0.2f, max(0.2f, plotH - updatedRaw.height - 0.2f))
        )
        objects = objects.map { if (it.id == updated.id) updated else it }
        saveObjects(listOf(updated))
    }

    fun deleteSelected() {
        val id = selectedId ?: return
        scope.launch(Dispatchers.IO) { dbMutex.withLock { container.db.deletePlotObject(id) } }
        objects = objects.filterNot { it.id == id }
        plantings = plantings.filterNot { it.bedId == id }
        selectedId = null
        plan = null
    }

    fun replaceBedPlantings(bedId: Long, list: List<BedPlanting>) {
        plantings = plantings.filterNot { it.bedId == bedId } + list
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock { container.db.replaceBedPlantings(bedId, list) }
        }
        plan = null
        planError = null
    }

    fun toggleCropInBed(bed: PlotObject, crop: Crop) {
        val current = plantings.filter { it.bedId == bed.id }
        val next = if (current.any { it.cropId == crop.id }) {
            current.filterNot { it.cropId == crop.id }
        } else {
            val spacing = max(0.24f, CompanionPlanner.spacingCm(crop) / 100f)
            val cols = ((bed.width - 0.3f) / spacing).toInt().coerceIn(1, 8)
            val stepX = (bed.width - 0.3f) / cols
            val idx = current.size
            val x = (0.15f + (idx % cols) * stepX + stepX / 2f)
                .coerceIn(0.12f, max(0.12f, bed.width - 0.12f))
            val y = (0.2f + (idx / cols) * 0.3f)
                .coerceIn(0.12f, max(0.12f, bed.height - 0.12f))
            current + BedPlanting(
                bedId = bed.id,
                cropId = crop.id,
                x = x,
                y = y,
                radius = min(0.18f, spacing / 2f).coerceIn(0.07f, 0.18f)
            )
        }
        replaceBedPlantings(bed.id, next)
    }

    fun runAutoPlan(bed: PlotObject) {
        val wantedIds = plantings.filter { it.bedId == bed.id }.map { it.cropId }.distinct()
        val wanted = crops.filter { it.id in wantedIds }
        if (wanted.isEmpty()) {
            planError = "Сначала выберите культуры, которые хотите посадить в эту грядку."
            return
        }
        planning = true
        planError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                container.companionService.buildPlan(
                    requested = wanted,
                    bedWidth = bed.width,
                    bedHeight = bed.height,
                    region = container.prefs.region
                )
            }
            plan = result
            if (result.slots.isNotEmpty()) {
                val applied = result.slots.map { slot ->
                    BedPlanting(
                        bedId = bed.id,
                        cropId = slot.cropId,
                        x = slot.x,
                        y = slot.y,
                        radius = slot.radius,
                        note = slot.reason,
                        auto = true
                    )
                }
                replaceBedPlantings(bed.id, applied)
                plan = result
            }
            planning = false
        }
    }

    fun autoFillAllBeds() {
        val beds = objects.filter { it.type == PlotObject.TYPE_BED }
            .sortedWith(compareBy<PlotObject> { it.y }.thenBy { it.x })
        val chosen = crops.filter { it.id in globalSelected }
        if (beds.isEmpty() || chosen.isEmpty()) {
            notice = "Добавьте грядки и выберите культуры"
            return
        }
        val generated = mutableListOf<BedPlanting>()
        val excluded = mutableSetOf<String>()
        beds.forEachIndexed { index, bed ->
            val rotated = chosen.drop(index % chosen.size) + chosen.take(index % chosen.size)
            val subset = rotated.take(minOf(chosen.size, 4))
            val local = CompanionPlanner.planLocally(subset, bed.width, bed.height)
            local.conflicts.forEach { excluded.add(it.cropName) }
            local.slots.forEach { slot ->
                generated.add(
                    BedPlanting(
                        bedId = bed.id,
                        cropId = slot.cropId,
                        x = slot.x,
                        y = slot.y,
                        radius = slot.radius,
                        note = slot.reason,
                        auto = true
                    )
                )
            }
        }
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                beds.forEach { bed ->
                    container.db.replaceBedPlantings(bed.id, generated.filter { it.bedId == bed.id })
                }
            }
            withContext(Dispatchers.Main) {
                plantings = generated
                selectedId = null
                plan = null
                planError = null
                notice = "Расставлено ${generated.size} растений по ${beds.size} грядкам" +
                    if (excluded.isNotEmpty()) " · исключены несовместимые: ${excluded.joinToString(", ")}" else ""
            }
        }
    }

    Column(Modifier.fillMaxSize().background(NightBackground)) {
        // Компактная панель инструментов карты
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AddChip(R.drawable.ic_bed, "Грядка") { addObject(PlotObject.TYPE_BED) }
            AddChip(R.drawable.ic_house, "Дом") { addObject(PlotObject.TYPE_HOUSE) }
            AddChip(R.drawable.ic_greenhouse, "Теплица") { addObject(PlotObject.TYPE_GREENHOUSE) }
            AddChip(R.drawable.ic_sprout, "Все грядки") { globalPickerOpen = true }
            IconButton(
                onClick = {
                    resizeMode = !resizeMode
                    notice = if (resizeMode) {
                        "Размер: тяните объект или его правый нижний угол пальцем"
                    } else {
                        "Перемещение: тяните объект пальцем, пустое место — камеру, два пальца — масштаб"
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_layout),
                    contentDescription = "Режим изменения размера пальцем",
                    tint = if (resizeMode) SagePrimary else TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = { zoom = (zoom - 0.2f).coerceIn(0.6f, 2.5f) },
                modifier = Modifier.size(34.dp)
            ) { Text("−", color = TextPrimary, style = MaterialTheme.typography.titleMedium) }
            IconButton(
                onClick = { zoom = (zoom + 0.2f).coerceIn(0.6f, 2.5f) },
                modifier = Modifier.size(34.dp)
            ) { Text("+", color = TextPrimary, style = MaterialTheme.typography.titleMedium) }
            IconButton(onClick = { sizeDialog = true }, modifier = Modifier.size(34.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_ruler),
                    contentDescription = "Размер участка",
                    tint = SagePrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        notice?.let { msg ->
            Text(
                text = msg,
                color = SageLight,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().background(NightSurfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                maxLines = 2
            )
        }

        // Полотно участка
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val density = LocalDensity.current
            val maxPxW = with(density) { maxWidth.toPx() }
            val maxPxH = with(density) { maxHeight.toPx() }
            val base = minOf(maxPxW / plotW, maxPxH / plotH)
            val pxPerM = base * zoom
            val canvasW = plotW * pxPerM
            val canvasH = plotH * pxPerM
            val left = (maxPxW - canvasW) / 2f + panOffset.x
            val top = (maxPxH - canvasH) / 2f + panOffset.y
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().background(MapPalette.Background)
            ) {
                PlotCanvas(
                    modifier = Modifier.offset {
                        IntOffset(left.roundToInt(), top.roundToInt())
                    },
                    objects = objects,
                    plantings = plantings,
                    cropsById = cropsById,
                    selectedId = selectedId,
                    resizeMode = resizeMode,
                    plotWidth = plotW,
                    plotHeight = plotH,
                    pxPerMeter = pxPerM,
                    zoom = zoom,
                    panOffset = panOffset,
                    onSelect = { selectedId = it; plan = null; planError = null },
                    onMoveObject = { id, dx, dy ->
                        objects = objects.map { o ->
                            if (o.id == id) o.copy(
                                x = (o.x + dx).coerceIn(0.2f, max(0.2f, plotW - o.width - 0.2f)),
                                y = (o.y + dy).coerceIn(0.2f, max(0.2f, plotH - o.height - 0.2f))
                            ) else o
                        }
                    },
                    onResizeObject = { id, dw, dh ->
                        objects = objects.map { o ->
                            if (o.id == id) {
                                val w = (o.width + dw).coerceIn(0.6f, plotW - 0.4f)
                                val h = (o.height + dh).coerceIn(0.4f, plotH - 0.4f)
                                o.copy(
                                    width = CompanionPlanner.roundDim(w),
                                    height = CompanionPlanner.roundDim(h),
                                    x = o.x.coerceIn(0.2f, max(0.2f, plotW - w - 0.2f)),
                                    y = o.y.coerceIn(0.2f, max(0.2f, plotH - h - 0.2f))
                                )
                            } else o
                        }
                    },
                    onCameraChange = { newZoom, newPan ->
                        zoom = newZoom.coerceIn(0.6f, 2.5f)
                        panOffset = newPan
                    },
                    onCommitDrag = { saveObjects(objects) }
                )
                if (objects.isEmpty()) {
                    EmptyState(
                        icon = R.drawable.ic_map,
                        title = "Пустой участок",
                        subtitle = "Добавьте грядку, дом или теплицу. Объекты двигаются пальцем, карта — пустым местом, два пальца — масштаб.",
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        HorizontalDivider(color = NightSurfaceVariant)
        // Панель выбранного объекта
        if (selected == null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(NightSurface)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_layout),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = SagePrimary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Нажмите на объект, чтобы задать размеры и подобрать культуры",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            ObjectPanel(
                obj = selected,
                plotWidth = plotW,
                plotHeight = plotH,
                plantings = plantings.filter { it.bedId == selected.id },
                cropsById = cropsById,
                plan = plan,
                planning = planning,
                error = planError,
                onUpdate = { updateSelected(it) },
                onDelete = { deleteSelected() },
                onOpenPicker = { pickerOpen = true },
                onToggleCrop = { toggleCropInBed(selected, it) },
                onAutoPlan = { runAutoPlan(selected) },
                onDismissError = { planError = null }
            )
        }
    }

    if (pickerOpen && selected != null && selected.type == PlotObject.TYPE_BED) {
        CropPickerDialog(
            title = "Культуры для «${selected.name}»",
            subtitle = "Нажмите на культуру, чтобы добавить или убрать её. Затем запустите автоподбор совместимости.",
            selectedIds = plantings.filter { it.bedId == selected.id }.map { it.cropId }.toSet(),
            allCrops = crops,
            onToggle = { toggleCropInBed(selected, it) },
            onDone = { pickerOpen = false },
            onClose = { pickerOpen = false }
        )
    }

    if (globalPickerOpen) {
        CropPickerDialog(
            title = "Культуры для всех грядок",
            subtitle = "Выберите культуры — приложение само расставит их по всем грядкам с учётом расстояний и совместимости.",
            selectedIds = globalSelected,
            allCrops = crops,
            onToggle = { crop ->
                globalSelected = if (crop.id in globalSelected) globalSelected - crop.id else globalSelected + crop.id
            },
            onDone = {
                globalPickerOpen = false
                autoFillAllBeds()
            },
            doneLabel = "Рассадить по всем грядкам",
            onClose = { globalPickerOpen = false }
        )
    }

    if (sizeDialog) {
        PlotSizeDialog(
            width = plotW,
            height = plotH,
            onApply = { w, h ->
                plotW = w
                plotH = h
                container.prefs.plotWidth = w
                container.prefs.plotHeight = h
                objects = objects.map { obj ->
                    obj.copy(
                        x = obj.x.coerceIn(0.2f, max(0.2f, w - obj.width - 0.2f)),
                        y = obj.y.coerceIn(0.2f, max(0.2f, h - obj.height - 0.2f))
                    )
                }.also { saveObjects(it) }
                panOffset = Offset.Zero
                zoom = 1f
                sizeDialog = false
            },
            onClose = { sizeDialog = false }
        )
    }
}

@Composable
private fun AddChip(icon: Int, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .background(NightSurfaceVariant, RoundedCornerShape(10.dp))
            .border(1.dp, MapPalette.Border.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp), tint = SagePrimary)
        Text(title, color = TextPrimary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ObjectPanel(
    obj: PlotObject,
    plotWidth: Float,
    plotHeight: Float,
    plantings: List<BedPlanting>,
    cropsById: Map<Long, Crop>,
    plan: CompanionPlan?,
    planning: Boolean,
    error: String?,
    onUpdate: (PlotObject) -> Unit,
    onDelete: () -> Unit,
    onOpenPicker: () -> Unit,
    onToggleCrop: (Crop) -> Unit,
    onAutoPlan: () -> Unit,
    onDismissError: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp)
            .background(NightSurface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(
                    when (obj.type) {
                        PlotObject.TYPE_HOUSE -> R.drawable.ic_house
                        PlotObject.TYPE_GREENHOUSE -> R.drawable.ic_greenhouse
                        else -> R.drawable.ic_bed
                    }
                ),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = SagePrimary
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = obj.name,
                onValueChange = { onUpdate(obj.copy(name = it)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.titleSmall
            )
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "Удалить объект",
                    tint = SoftError
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DimStepper("Ширина", obj.width, 0.5f, 1f, plotWidth - 0.4f) {
                onUpdate(obj.copy(width = it))
            }
            DimStepper("Глубина", obj.height, 0.2f, 0.6f, plotHeight - 0.4f) {
                onUpdate(obj.copy(height = it))
            }
        }

        if (obj.type != PlotObject.TYPE_BED) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (obj.type) {
                    PlotObject.TYPE_HOUSE -> "Дом отмечен на плане как ориентир: учитывайте его тень и расстояние до грядок."
                    else -> "В теплице обычно выращивают томаты, огурцы и перцы; рядом удобно поставить компост и источник воды."
                },
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            return
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = NightSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        SectionHeader(icon = R.drawable.ic_sprout, title = "Что посадить в грядке")

        val chosenIds = plantings.map { it.cropId }.distinct()
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            chosenIds.forEach { id ->
                val crop = cropsById[id]
                if (crop == null) return@forEach
                FilterChip(
                    selected = true,
                    onClick = { onToggleCrop(crop) },
                    label = { Text(crop.name, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF274236),
                        selectedLabelColor = SageLight
                    )
                )
            }
            FilterChip(
                selected = false,
                onClick = onOpenPicker,
                label = { Text("+ Культура") },
                colors = FilterChipDefaults.filterChipColors(labelColor = SagePrimary)
            )
        }

        Spacer(Modifier.height(8.dp))
        if (error != null) {
            MessageBanner(text = error, isError = true, modifier = Modifier.padding(bottom = 8.dp))
        }
        Button(
            onClick = onAutoPlan,
            enabled = !planning && chosenIds.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SagePrimary, contentColor = NightBackground)
        ) {
            if (planning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = NightBackground)
                Spacer(Modifier.width(8.dp))
                Text("Подбираю соседей по интернету...")
            } else {
                Icon(painter = painterResource(R.drawable.ic_layout), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Рассадить по совместимости")
            }
        }

        plan?.let { result ->
            Spacer(Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = NightSurfaceVariant)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (result.online) "План составлен с ИИ и поиском в интернете"
                            else "План по агрономическим правилам",
                            color = SageLight,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(result.summary, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    val grouped = result.slots.groupBy { it.name }
                    for ((name, slots) in grouped) {
                        val row = slots.first().rowLabel
                        val reason = slots.first().reason
                        Text(
                            "$name · ${slots.size} шт. · $row" +
                                if (reason.isNotBlank()) "\n  ${reason}" else "",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (result.conflicts.isNotEmpty()) {
                        HorizontalDivider(color = MapPalette.Border.copy(alpha = 0.4f))
                        Text("Не сажайте вместе:", color = WarmGold, style = MaterialTheme.typography.labelLarge)
                        for (conflict in result.conflicts) {
                            Text(
                                buildString {
                                    append(conflict.cropName)
                                    if (conflict.withName.isNotBlank()) append(" с ${conflict.withName}")
                                    if (conflict.reason.isNotBlank()) append(" — ${conflict.reason}")
                                },
                                color = SoftError,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (result.sources.isNotEmpty()) {
                        Text(
                            "Источники: ${result.sources.take(4).joinToString(", ")}",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
        if (plan == null && plantings.isNotEmpty()) {
            Text(
                "Оранжевое кольцо на карте — конфликт соседей. Нажмите «Рассадить по совместимости», чтобы приложение подобрало дружный состав.",
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (error != null) {
            TextButton(onClick = onDismissError) { Text("Скрыть", color = SageLight) }
        }
    }
}

@Composable
private fun DimStepper(
    label: String,
    value: Float,
    step: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .background(NightSurfaceVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$label: ${CompanionPlanner.roundDim(value).toString().replace('.', ',')} м",
            color = TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = { onChange(CompanionPlanner.roundDim((value - step).coerceIn(min, max))) },
            modifier = Modifier.size(28.dp)
        ) { Text("−", color = TextPrimary) }
        IconButton(
            onClick = { onChange(CompanionPlanner.roundDim((value + step).coerceIn(min, max))) },
            modifier = Modifier.size(28.dp)
        ) { Text("+", color = TextPrimary) }
    }
}

@Composable
private fun CropPickerDialog(
    title: String,
    subtitle: String,
    selectedIds: Set<Long>,
    allCrops: List<Crop>,
    onToggle: (Crop) -> Unit,
    onDone: () -> Unit,
    doneLabel: String = "Готово",
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("all") }
    val existingNames = allCrops.filter { it.id in selectedIds }.map { it.name }
    val filtered = allCrops.filter { crop ->
        (category == "all" || crop.category == category) &&
            (query.isBlank() || crop.name.contains(query, ignoreCase = true))
    }
    Dialog(onDismissRequest = onClose) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface)
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск культуры", color = TextSecondary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("all" to "Все", "vegetable" to "Овощи", "fruit" to "Фрукты", "flower" to "Цветы")
                        .forEach { (key, title) ->
                            FilterChip(
                                selected = category == key,
                                onClick = { category = key },
                                label = { Text(title) }
                            )
                        }
                }
                HorizontalDivider(color = NightSurfaceVariant)
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.id }) { crop ->
                        val selected = existingNames.contains(crop.name)
                        val conflict = existingNames.firstOrNull {
                            CompanionPlanner.conflictBetween(crop.name, it) != null
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onToggle(crop) }
                                .background(
                                    if (selected) Color(0xFF254235) else NightSurfaceVariant,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    crop.name,
                                    color = if (selected) SageLight else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (selected) "в грядке" else "добавить",
                                    color = if (selected) SagePrimary else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            val advice = CompanionPlanner.friendAdvice(crop, allCrops)
                            if (advice.isNotBlank()) {
                                Text(
                                    advice,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (conflict != null && !selected) {
                                Text(
                                    "Не дружит с $conflict: ${CompanionPlanner.conflictBetween(crop.name, conflict)}",
                                    color = SoftError,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = SagePrimary, contentColor = NightBackground)
                ) { Text(doneLabel) }
            }
        }
    }
}

@Composable
private fun PlotSizeDialog(
    width: Float,
    height: Float,
    onApply: (Float, Float) -> Unit,
    onClose: () -> Unit
) {
    var w by remember { mutableStateOf(width.toString().replace('.', ',')) }
    var h by remember { mutableStateOf(height.toString().replace('.', ',')) }
    val parsedW = w.replace(',', '.').toFloatOrNull()?.coerceIn(8f, 30f)
    val parsedH = h.replace(',', '.').toFloatOrNull()?.coerceIn(6f, 24f)
    Dialog(onDismissRequest = onClose) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Размер участка", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Сетка на карте соответствует метрам. Укажите реальные размеры участка, чтобы проще планировать посадки.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = w, onValueChange = { w = it },
                        label = { Text("Ширина, м") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = h, onValueChange = { h = it },
                        label = { Text("Глубина, м") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("Отмена", color = TextSecondary) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { if (parsedW != null && parsedH != null) onApply(parsedW, parsedH) },
                        enabled = parsedW != null && parsedH != null,
                        colors = ButtonDefaults.buttonColors(containerColor = SagePrimary, contentColor = NightBackground)
                    ) { Text("Применить") }
                }
            }
        }
    }
}
