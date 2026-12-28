package com.dachacare.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.CareSeedData
import com.dachacare.app.data.Crop
import com.dachacare.app.data.SearchOutcome
import com.dachacare.app.data.Treatment
import com.dachacare.app.ui.components.EmptyState
import com.dachacare.app.ui.components.IconLabel
import com.dachacare.app.ui.components.InfoBox
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.components.SearchResultCard
import com.dachacare.app.ui.components.SectionHeader
import com.dachacare.app.ui.components.TreatmentCard
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.util.actionIcon
import com.dachacare.app.util.actionTitle
import com.dachacare.app.util.categoryIcon
import com.dachacare.app.util.categoryTitle
import com.dachacare.app.util.cropIcon
import com.dachacare.app.util.formatMonths
import com.dachacare.app.util.openUrl
import com.dachacare.app.util.treatmentPurposeTitle
import kotlinx.coroutines.launch

private val CATEGORIES = listOf(
    "all" to "Все",
    "vegetable" to "Овощи",
    "fruit" to "Фрукты",
    "flower" to "Цветы"
)

private const val MODE_SPACING = 0
private const val MODE_VARIETY = 1
private const val MODE_ADVICE = 2
private const val MODE_PRUNING = 3
private const val MODE_GROWTH = 4

@Composable
fun CropsScreen(
    container: AppContainer,
    onOpenSearch: (Long, Int) -> Unit,
    onOpenEvents: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var crops by remember { mutableStateOf(emptyList<Crop>()) }
    var category by remember { mutableStateOf("all") }
    var filter by remember { mutableStateOf("") }
    var detailCrop by remember { mutableStateOf<Crop?>(null) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var lastMode by remember { mutableStateOf(MODE_SPACING) }
    var region by remember { mutableStateOf(container.prefs.region) }
    var varietyDraft by remember { mutableStateOf("") }
    var treatments by remember { mutableStateOf(emptyList<Treatment>()) }
    var treatmentFilter by remember { mutableStateOf("all") }
    var treatmentOutcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var treatmentBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        crops = container.db.getAllCrops()
    }

    fun reloadDetail(crop: Crop) {
        crops = container.db.getAllCrops()
        detailCrop = container.db.getCrop(crop.id)
        treatments = container.db.getTreatments(crop.id)
    }

    val active = detailCrop
    if (active != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    detailCrop = null
                    outcome = null
                    notice = null
                }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "Назад",
                        tint = SagePrimary
                    )
                }
                Text(
                    text = active.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(categoryIcon(active.category)),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = SagePrimary
                )
                Text(
                    text = "${categoryTitle(active.category)}${if (active.latin.isNotBlank()) " · ${active.latin}" else ""}",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            InfoBox(
                icon = R.drawable.ic_ruler,
                title = "Оптимальное расстояние: ${active.spacingCm.ifBlank { "—" }} см" +
                    if (active.rowSpacingCm.isNotBlank()) " · между рядами ${active.rowSpacingCm} см" else "",
                body = active.spacingNotes.ifBlank { "Глубина посадки: ${active.plantingDepthCm.ifBlank { "—" }} см" }
            )
            InfoBox(
                icon = R.drawable.ic_leaf,
                title = "Рекомендуемые сорта",
                body = active.variety.ifBlank { "Данные не указаны" }
            )
            InfoBox(
                icon = R.drawable.ic_sun,
                title = "Условия: ${active.sunlight.ifBlank { "—" }} · посев ${formatMonths(active.seedMonths)}",
                body = "Почва: ${active.soil.ifBlank { "—" }}\n" +
                    "Уход: ${active.careNotes.ifBlank { "—" }}\n" +
                    "Сбор / цветение: ${formatMonths(active.harvestMonths)}"
            )
            val careGuide = CareSeedData.guideFor(active)
            InfoBox(
                icon = R.drawable.ic_pruning,
                title = "Обрезка (${formatMonths(careGuide.pruningMonths)})",
                body = careGuide.pruning
            )
            InfoBox(
                icon = R.drawable.ic_pinching,
                title = "Уход в период роста: прищипывание, пасынки (${formatMonths(careGuide.growthMonths)})",
                body = careGuide.growthCare
            )

            SectionHeader(R.drawable.ic_calendar, "Календарь событий по культуре", Modifier.fillMaxWidth())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NightSurface, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val entries = container.db.getCalendar(active.id)
                entries.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(color = NightSurfaceVariant)
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(actionIcon(entry.action)),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp).padding(top = 2.dp),
                            tint = SagePrimary
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = actionTitle(entry.action),
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = formatMonths(entry.months),
                                color = SageLight,
                                style = MaterialTheme.typography.labelMedium
                            )
                            if (entry.description.isNotBlank()) {
                                Text(
                                    text = entry.description,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = { onOpenEvents(active.id) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painter = painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Журнал событий этой культуры")
            }

            HorizontalDivider(color = NightSurfaceVariant)
            SectionHeader(R.drawable.ic_flask, "Обработка: чем и зачем (офлайн)", Modifier.fillMaxWidth())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("all", "growth", "pests", "diseases").forEach { key ->
                    val label = if (key == "all") "Все цели" else treatmentPurposeTitle(key)
                    FilterChip(
                        selected = treatmentFilter == key,
                        onClick = { treatmentFilter = key },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            treatments
                .filter { treatmentFilter == "all" || it.purpose == treatmentFilter }
                .forEach { tr -> TreatmentCard(treatment = tr) }

            Button(
                onClick = {
                    treatmentBusy = true
                    treatmentOutcome = null
                    scope.launch {
                        val res = container.searchRepository.searchTreatment(active, region, treatmentFilter)
                        treatmentOutcome = res
                        treatmentBusy = false
                        if (res.error != null) notice = res.error
                    }
                },
                enabled = !treatmentBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (treatmentBusy) "Ищем..." else "Найти лучшую обработку в интернете")
            }
            if (treatmentBusy) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            }
            treatmentOutcome?.let { res ->
                res.results.forEach { item ->
                    SearchResultCard(result = item, onOpenUrl = { openUrl(context, it) })
                }
            }

            HorizontalDivider(color = NightSurfaceVariant)
            SectionHeader(R.drawable.ic_globe, "Поиск в интернете (по требованию)", Modifier.fillMaxWidth())

            OutlinedTextField(
                value = region,
                onValueChange = {
                    region = it
                    container.prefs.region = it
                },
                label = { Text("Ваш регион") },
                placeholder = { Text("Например: Московская область") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        lastMode = MODE_SPACING
                        busy = true
                        notice = null
                        outcome = null
                        scope.launch {
                            val res = container.searchRepository.searchSpacing(active, region)
                            outcome = res
                            busy = false
                            if (res.error != null) notice = res.error
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painter = painterResource(R.drawable.ic_ruler), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Расстояние", maxLines = 1)
                }
                Button(
                    onClick = {
                        lastMode = MODE_VARIETY
                        busy = true
                        notice = null
                        outcome = null
                        scope.launch {
                            val res = container.searchRepository.searchVarieties(active, region)
                            outcome = res
                            busy = false
                            if (res.error != null) notice = res.error
                            varietyDraft = res.results.firstOrNull()?.title ?: active.variety
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painter = painterResource(R.drawable.ic_leaf), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Сорт", maxLines = 1)
                }
            }
            Button(
                onClick = {
                    lastMode = MODE_ADVICE
                    busy = true
                    notice = null
                    outcome = null
                    scope.launch {
                        val res = container.searchRepository.searchCropAdvice(active, region)
                        outcome = res
                        busy = false
                        if (res.error != null) notice = res.error
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Информация о выращивании (поиск в интернете)")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        lastMode = MODE_PRUNING
                        busy = true
                        notice = null
                        outcome = null
                        scope.launch {
                            val res = container.searchRepository.searchPruning(active, region)
                            outcome = res
                            busy = false
                            if (res.error != null) notice = res.error
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painter = painterResource(R.drawable.ic_pruning), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Обрезка", maxLines = 1)
                }
                Button(
                    onClick = {
                        lastMode = MODE_GROWTH
                        busy = true
                        notice = null
                        outcome = null
                        scope.launch {
                            val res = container.searchRepository.searchGrowthCare(active, region)
                            outcome = res
                            busy = false
                            if (res.error != null) notice = res.error
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painter = painterResource(R.drawable.ic_pinching), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Пасынки", maxLines = 1)
                }
            }

            if (busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            }
            notice?.let { MessageBanner(it, isError = true) }
            outcome?.let { res ->
                if (lastMode == MODE_SPACING && res.suggestedSpacing != null) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = NightSurfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Найденное расстояние: ${res.suggestedSpacing}",
                                color = SageLight,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Это предположение по найденным текстам — сверьтесь с источником ниже.",
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = {
                                container.db.updateCropSpacing(active.id, res.suggestedSpacing.replace(" см", "", ignoreCase = true))
                                reloadDetail(active)
                                notice = "Расстояние сохранено в базе: ${res.suggestedSpacing}"
                            }) {
                                Icon(painter = painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Сохранить в базу")
                            }
                        }
                    }
                }
                if (lastMode == MODE_VARIETY && res.results.isNotEmpty()) {
                    OutlinedTextField(
                        value = varietyDraft,
                        onValueChange = { varietyDraft = it },
                        label = { Text("Выбранный сорт для сохранения") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            if (varietyDraft.isNotBlank()) {
                                container.db.updateCropVariety(active.id, varietyDraft.trim())
                                reloadDetail(active)
                                notice = "Сорт сохранён в базе"
                            }
                        },
                        enabled = varietyDraft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Сохранить сорт в базу")
                    }
                }
                if (res.results.isNotEmpty()) {
                    Text(
                        "Найденные источники (${res.results.size}):",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    res.results.forEach { item ->
                        SearchResultCard(result = item, onOpenUrl = { openUrl(context, it) })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        return
    }

    // Список культур
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            label = { Text("Поиск по справочнику") },
            placeholder = { Text("Название, сорт, латинское имя") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            leadingIcon = {
                Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp))
            }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CATEGORIES.forEach { (key, label) ->
                FilterChip(
                    selected = category == key,
                    onClick = { category = key },
                    label = { Text(label) },
                    leadingIcon = if (category == key) {
                        { Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null
                )
            }
        }

        val visible = crops.filter { c ->
            (category == "all" || c.category == category) &&
                (filter.isBlank() ||
                    c.name.contains(filter, ignoreCase = true) ||
                    c.latin.contains(filter, ignoreCase = true) ||
                    c.variety.contains(filter, ignoreCase = true))
        }
        if (visible.isEmpty()) {
            EmptyState(R.drawable.ic_sprout, "Культуры не найдены", "Попробуйте другой фильтр или запрос")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { crop ->
                    CropCard(
                        crop = crop,
                        onDetails = {
                            detailCrop = crop
                            treatments = container.db.getTreatments(crop.id)
                            treatmentOutcome = null
                            treatmentFilter = "all"
                            outcome = null
                            notice = null
                            region = container.prefs.region
                        },
                        onSpacing = { onOpenSearch(crop.id, MODE_SPACING) },
                        onVariety = { onOpenSearch(crop.id, MODE_VARIETY) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CropCard(
    crop: Crop,
    onDetails: () -> Unit,
    onSpacing: () -> Unit,
    onVariety: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NightSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = NightSurfaceVariant),
                    modifier = Modifier.size(44.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(cropIcon(crop.iconKey)),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = SagePrimary
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = crop.name,
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${categoryTitle(crop.category)}${if (crop.latin.isNotBlank()) " · ${crop.latin}" else ""}",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                }
            }
            IconLabel(
                icon = R.drawable.ic_ruler,
                text = "Расстояние: ${crop.spacingCm.ifBlank { "—" }} см · в ряду ${crop.rowSpacingCm.ifBlank { "—" }} см",
                color = SageLight,
                maxLines = 2
            )
            IconLabel(
                icon = R.drawable.ic_leaf,
                text = crop.variety.ifBlank { "Сорта не указаны" },
                color = TextSecondary,
                maxLines = 2
            )
            FilledTonalButton(onClick = onDetails, modifier = Modifier.fillMaxWidth()) {
                Icon(painter = painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Карточка и календарь")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSpacing, modifier = Modifier.weight(1f)) {
                    Icon(painter = painterResource(R.drawable.ic_ruler), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Расстояние", maxLines = 1)
                }
                OutlinedButton(onClick = onVariety, modifier = Modifier.weight(1f)) {
                    Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Сорт", maxLines = 1)
                }
            }
        }
    }
}
