package com.dachacare.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.ActionType
import com.dachacare.app.data.Crop
import com.dachacare.app.data.SearchOutcome
import com.dachacare.app.ui.components.SearchResultCard
import com.dachacare.app.ui.components.TreatmentCard
import com.dachacare.app.ui.components.EmptyState
import com.dachacare.app.ui.components.IconLabel
import com.dachacare.app.ui.components.SectionHeader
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

private val CATEGORIES = listOf(
    "all" to "Все",
    "vegetable" to "Овощи",
    "fruit" to "Фрукты",
    "flower" to "Цветы"
)

@Composable
fun CropsScreen(
    container: AppContainer,
    onOpenSearch: (Long, Int) -> Unit,
    onOpenEvents: (Long) -> Unit
) {
    var crops by remember { mutableStateOf(emptyList<Crop>()) }
    var category by remember { mutableStateOf("all") }
    var filter by remember { mutableStateOf("") }
    var detailCrop by remember { mutableStateOf<Crop?>(null) }
    var region by remember { mutableStateOf(container.prefs.region) }
    var onlineAdvice by remember { mutableStateOf(emptyMap<String, String>()) }
    var treatmentOutcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var treatmentBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        crops = container.db.getAllCrops()
    }

    val active = detailCrop
    if (active != null) {
        LaunchedEffect(active.id, region) {
            val crop = active
            if (!container.searchRepository.isOnline()) return@LaunchedEffect
            val tips = mutableMapOf<String, String>()
            runCatching {
                val pruning = container.searchRepository.searchPruning(crop, region)
                pruning.results.firstOrNull()?.let { r ->
                    tips[ActionType.PRUNING.key] = r.snippet.ifBlank { r.title }
                }
            }
            runCatching {
                val growth = container.searchRepository.searchGrowthCare(crop, region)
                growth.results.firstOrNull()?.let { r ->
                    tips[ActionType.GROWTH_CARE.key] = r.snippet.ifBlank { r.title }
                }
            }
            onlineAdvice = tips
        }

        LaunchedEffect(active.id, region) {
            treatmentOutcome = null
            if (!container.searchRepository.isOnline()) return@LaunchedEffect
            treatmentBusy = true
            treatmentOutcome = runCatching {
                container.searchRepository.searchTreatment(active, region, "all")
            }.getOrNull()
            treatmentBusy = false
        }

        val entries = container.db.getCalendar(active.id)
        val area = region.ifBlank { "без указания области" }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { detailCrop = null }) {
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

            SectionHeader(R.drawable.ic_calendar, "Календарь · авто подбор для «$area»", Modifier.fillMaxWidth())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NightSurface, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val autoLine = listOfNotNull(
                    active.spacingCm.takeIf { it.isNotBlank() }?.let { "между растениями $it см" },
                    active.rowSpacingCm.takeIf { it.isNotBlank() }?.let { "между рядами $it см" },
                    active.soil.takeIf { it.isNotBlank() }?.let { "почва: $it" },
                    active.variety.takeIf { it.isNotBlank() }?.let { "сорта: $it" }
                ).joinToString(" · ")
                if (autoLine.isNotBlank()) {
                    Text(autoLine, color = SageLight, style = MaterialTheme.typography.bodySmall)
                }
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
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                            onlineAdvice[entry.action]?.let { tip ->
                                if (tip.isNotBlank()) {
                                    Text(
                                        text = "Из интернета (без Википедии): $tip",
                                        color = SageLight,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val treatments = container.db.getTreatments(active.id)
            val order = listOf("diseases", "pests", "ripening", "growth")
            val sorted = treatments.sortedBy { order.indexOf(it.purpose).let { i -> if (i < 0) 99 else i } }
            SectionHeader(R.drawable.ic_flask, "Обработка и удобрения", Modifier.fillMaxWidth())
            if (sorted.isEmpty()) {
                Text(
                    "Для этой культуры пока нет рекомендаций в справочнике.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            sorted.forEach { tr -> TreatmentCard(treatment = tr) }

            SectionHeader(R.drawable.ic_globe, "Готовые ответы из интернета", Modifier.fillMaxWidth())
            Button(
                onClick = {
                    treatmentBusy = true
                    treatmentOutcome = null
                    scope.launch {
                        treatmentOutcome = runCatching {
                            container.searchRepository.searchTreatment(active, region, "all")
                        }.getOrNull()
                        treatmentBusy = false
                    }
                },
                enabled = !treatmentBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (treatmentBusy) "Ищем..." else "Обновить из интернета")
            }
            if (treatmentBusy) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            }
            treatmentOutcome?.let { res ->
                if (res.results.isEmpty() && res.error != null) {
                    Text(res.error, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                res.results.forEach { item -> SearchResultCard(result = item) }
            }
            Spacer(Modifier.size(16.dp))
        }
        return
    }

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
                        onDetails = { detailCrop = crop }
                    )
                }
            }
        }
    }
}

@Composable
private fun CropCard(
    crop: Crop,
    onDetails: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NightSurface),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onDetails)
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
                Icon(
                    painter = painterResource(categoryIcon(crop.category)),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = SagePrimary
                )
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
        }
    }
}
