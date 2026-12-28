package com.dachacare.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.Crop
import com.dachacare.app.data.SearchOutcome
import com.dachacare.app.ui.components.IconLabel
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.components.SearchResultCard
import com.dachacare.app.ui.components.SectionHeader
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.util.categoryTitle
import com.dachacare.app.util.openUrl
import kotlinx.coroutines.launch

private const val MODE_SPACING = 0
private const val MODE_VARIETY = 1
private const val MODE_GENERAL = 2
private const val MODE_ADVICE = 3
private const val MODE_TREATMENT = 4
private const val MODE_PRUNING = 5
private const val MODE_GROWTH = 6

@Composable
fun SearchScreen(
    container: AppContainer,
    initialCropId: Long = 0L,
    initialMode: Int = MODE_SPACING
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var crops by remember { mutableStateOf(emptyList<Crop>()) }
    var selectedCropId by remember { mutableStateOf(initialCropId) }
    var mode by remember { mutableStateOf(initialMode.coerceIn(0, 6)) }
    var region by remember { mutableStateOf(container.prefs.region) }
    var freeQuery by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerFilter by remember { mutableStateOf("") }
    var varietyDraft by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        crops = container.db.getAllCrops()
        if (selectedCropId == 0L) selectedCropId = crops.firstOrNull()?.id ?: 0L
    }

    val selectedCrop: Crop? = crops.firstOrNull { it.id == selectedCropId }

    val queryPreview = when (mode) {
        MODE_SPACING -> "${selectedCrop?.name ?: "Культура"} расстояние между растениями при посадке схема посадки " +
            region.ifBlank { "(без региона)" }
        MODE_VARIETY -> "лучший сорт ${selectedCrop?.name ?: "культуры"} для ${region.ifBlank { "средняя полоса" }}"
        MODE_ADVICE -> "${selectedCrop?.name ?: "Культура"} выращивание уход посадка советы как лучше " +
            region.ifBlank { "(без региона)" }
        MODE_TREATMENT -> "${selectedCrop?.name ?: "Культура"} лучшая обработка удобрение от вредителей и болезней " +
            region.ifBlank { "(без региона)" }
        MODE_PRUNING -> "${selectedCrop?.name ?: "Культура"} обрезка когда и как правильно схема и сроки " +
            region.ifBlank { "(без региона)" }
        MODE_GROWTH -> "${selectedCrop?.name ?: "Культура"} прищипывание пасынкование уход во время роста " +
            region.ifBlank { "(без региона)" }
        else -> freeQuery.ifBlank { "Введите вопрос о выращивании" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(R.drawable.ic_globe, "Онлайн-поиск по требованию", Modifier.fillMaxWidth())
        Text(
            text = "Интернет используется только при нажатии кнопки поиска. Вся база культур и календарь доступны офлайн.",
            color = TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = mode == MODE_SPACING,
                onClick = { mode = MODE_SPACING; outcome = null; notice = null },
                label = { Text("Расстояние", maxLines = 1) }
            )
            FilterChip(
                selected = mode == MODE_VARIETY,
                onClick = { mode = MODE_VARIETY; outcome = null; notice = null },
                label = { Text("Сорт", maxLines = 1) }
            )
            FilterChip(
                selected = mode == MODE_ADVICE,
                onClick = { mode = MODE_ADVICE; outcome = null; notice = null },
                label = { Text("О культуре", maxLines = 1) }
            )
            FilterChip(
                selected = mode == MODE_TREATMENT,
                onClick = { mode = MODE_TREATMENT; outcome = null; notice = null },
                label = { Text("Обработка", maxLines = 1) }
            )
            FilterChip(
                selected = mode == MODE_GENERAL,
                onClick = { mode = MODE_GENERAL; outcome = null; notice = null },
                label = { Text("Вопрос", maxLines = 1) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = mode == MODE_PRUNING,
                onClick = { mode = MODE_PRUNING; outcome = null; notice = null },
                label = { Text("Обрезка", maxLines = 1) }
            )
            FilterChip(
                selected = mode == MODE_GROWTH,
                onClick = { mode = MODE_GROWTH; outcome = null; notice = null },
                label = { Text("Прищипка / пасынки", maxLines = 1) }
            )
        }

        if (mode != MODE_GENERAL) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = NightSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(com.dachacare.app.util.cropIcon(selectedCrop?.iconKey ?: "")),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = SagePrimary
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = selectedCrop?.name ?: "Выберите культуру",
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = selectedCrop?.let { categoryTitle(it.category) } ?: "",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = { showPicker = true }) {
                        Text("Выбрать")
                    }
                }
            }
        }

        OutlinedTextField(
            value = region,
            onValueChange = {
                region = it
                container.prefs.region = it
            },
            label = { Text("Регион выращивания") },
            placeholder = { Text("Например: Ленинградская область") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = {
                Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
            }
        )

        if (mode == MODE_GENERAL) {
            OutlinedTextField(
                value = freeQuery,
                onValueChange = { freeQuery = it },
                label = { Text("Ваш вопрос") },
                placeholder = { Text("Например: когда обрабатывать томаты от фитофторы") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3
            )
        } else {
            Text(
                text = "Запрос: $queryPreview",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = {
                busy = true
                notice = null
                outcome = null
                scope.launch {
                    val result = when (mode) {
                        MODE_SPACING -> container.searchRepository.searchSpacing(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region
                        )
                        MODE_VARIETY -> container.searchRepository.searchVarieties(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region
                        )
                        MODE_ADVICE -> container.searchRepository.searchCropAdvice(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region
                        )
                        MODE_TREATMENT -> container.searchRepository.searchTreatment(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region,
                            "all"
                        )
                        MODE_PRUNING -> container.searchRepository.searchPruning(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region
                        )
                        MODE_GROWTH -> container.searchRepository.searchGrowthCare(
                            selectedCrop ?: Crop(name = "растения", category = "vegetable"),
                            region
                        )
                        else -> {
                            if (freeQuery.isBlank()) {
                                busy = false
                                notice = "Введите вопрос для поиска"
                                return@launch
                            }
                            container.searchRepository.searchGeneral(freeQuery)
                        }
                    }
                    outcome = result
                    if (mode == MODE_VARIETY) {
                        varietyDraft = result.results.firstOrNull()?.title ?: selectedCrop?.variety.orEmpty()
                    }
                    busy = false
                    if (result.error != null) notice = result.error
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (busy) "Ищем..." else "Искать в интернете")
        }

        if (busy) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            }
        }
        notice?.let { MessageBanner(it, isError = true) }

        val res = outcome
        if (res != null) {
            if (res.suggestedSpacing != null && selectedCrop != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NightSurfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconLabel(
                            icon = R.drawable.ic_ruler,
                            text = "Предполагаемое расстояние: ${res.suggestedSpacing}",
                            color = SageLight
                        )
                        Text(
                            "Оценка по текстам найденных источников. Всегда проверяйте рекомендацию.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = {
                            container.db.updateCropSpacing(
                                selectedCrop.id,
                                res.suggestedSpacing.replace(" см", "", ignoreCase = true)
                            )
                            notice = "Сохранено для «${selectedCrop.name}»: ${res.suggestedSpacing}"
                        }) {
                            Icon(painter = painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Сохранить в базу")
                        }
                    }
                }
            }

            if (mode == MODE_VARIETY && selectedCrop != null && res.results.isNotEmpty()) {
                OutlinedTextField(
                    value = varietyDraft,
                    onValueChange = { varietyDraft = it },
                    label = { Text("Сорт для сохранения в «${selectedCrop.name}»") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (varietyDraft.isNotBlank()) {
                            container.db.updateCropVariety(selectedCrop.id, varietyDraft.trim())
                            notice = "Сорт сохранён для «${selectedCrop.name}»"
                        }
                    },
                    enabled = varietyDraft.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сохранить сорт")
                }
            }

            if (res.results.isNotEmpty()) {
                SectionHeader(R.drawable.ic_database, "Результаты (${res.results.size})", Modifier.fillMaxWidth())
                res.results.forEach { item ->
                    SearchResultCard(result = item, onOpenUrl = { openUrl(context, it) })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showPicker) {
        val filtered = crops.filter {
            pickerFilter.isBlank() || it.name.contains(pickerFilter, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Выберите культуру") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pickerFilter,
                        onValueChange = { pickerFilter = it },
                        label = { Text("Поиск") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filtered, key = { it.id }) { item ->
                            TextButton(
                                onClick = {
                                    selectedCropId = item.id
                                    showPicker = false
                                    outcome = null
                                    notice = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(item.name, color = TextPrimary, modifier = Modifier.weight(1f))
                                Text(categoryTitle(item.category), color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) { Text("Закрыть") }
            }
        )
    }
}
