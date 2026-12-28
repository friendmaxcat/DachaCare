package com.dachacare.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.dachacare.app.data.ActionType
import com.dachacare.app.data.CalendarEntry
import com.dachacare.app.data.Crop
import com.dachacare.app.data.GardenEvent
import com.dachacare.app.data.SearchOutcome
import com.dachacare.app.data.Treatment
import com.dachacare.app.ui.components.EmptyState
import com.dachacare.app.ui.components.IconLabel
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
import com.dachacare.app.util.categoryTitle
import com.dachacare.app.util.cropIcon
import com.dachacare.app.util.formatDisplayDate
import com.dachacare.app.util.formatMillis
import com.dachacare.app.util.formatMonths
import com.dachacare.app.util.formatIsoDate
import com.dachacare.app.util.openUrl
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(
    container: AppContainer,
    initialCropId: Long = 0L
) {
    var crops by remember { mutableStateOf(emptyList<Crop>()) }
    var selectedCropIds by remember {
        mutableStateOf(if (initialCropId > 0L) setOf(initialCropId) else emptySet<Long>())
    }
    var action by remember { mutableStateOf(ActionType.SEEDLING) }
    var fertilizer by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showCropPicker by remember { mutableStateOf(false) }
    var pickerFilter by remember { mutableStateOf("") }
    var showAllEvents by remember { mutableStateOf(false) }
    var events by remember { mutableStateOf(emptyList<GardenEvent>()) }
    var calendar by remember { mutableStateOf(emptyList<CalendarEntry>()) }
    var treatments by remember { mutableStateOf(emptyList<Treatment>()) }
    var treatmentFilter by remember { mutableStateOf("all") }
    var treatmentOutcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var treatmentBusy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        crops = container.db.getAllCrops()
        if (selectedCropIds.isEmpty()) {
            crops.firstOrNull()?.id?.let { selectedCropIds = setOf(it) }
        }
    }

    fun refresh() {
        events = if (showAllEvents) container.db.getEvents() else container.db.getEventsForCrops(selectedCropIds)
        calendar = container.db.getCalendarForCrops(selectedCropIds)
        treatments = container.db.getTreatmentsForCrops(selectedCropIds)
    }

    LaunchedEffect(selectedCropIds, showAllEvents) {
        refresh()
    }

    val selectedCrops = crops.filter { it.id in selectedCropIds }
    val firstCrop = selectedCrops.firstOrNull()
    val multiple = selectedCrops.size > 1
    val cropLabel = when {
        selectedCrops.isEmpty() -> "Культура не выбрана"
        multiple -> "Выбрано культур: ${selectedCrops.size}"
        else -> firstCrop!!.name
    }
    val journalLabel = when {
        showAllEvents -> "все культуры"
        selectedCrops.isEmpty() -> "—"
        multiple -> selectedCrops.take(2).joinToString(", ") { it.name } +
            if (selectedCrops.size > 2) " и др." else ""
        else -> firstCrop!!.name
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(R.drawable.ic_calendar, "Таблица событий", Modifier.fillMaxWidth())

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            if (multiple) R.drawable.ic_sprout else cropIcon(firstCrop?.iconKey ?: "")
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = SagePrimary
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = cropLabel,
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (multiple) selectedCrops.joinToString(", ") { it.name }
                            else firstCrop?.let { categoryTitle(it.category) } ?: "",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    }
                    TextButton(onClick = { showCropPicker = true }) {
                        Text("Выбрать")
                    }
                }
                if (multiple) {
                    Text(
                        "Событие будет сохранено для каждой выбранной культуры",
                        color = SageLight,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedCrops.forEach { crop ->
                            FilterChip(
                                selected = true,
                                onClick = { selectedCropIds = selectedCropIds - crop.id },
                                label = { Text(crop.name, maxLines = 1) },
                                trailingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = "Убрать ${crop.name}",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        SectionHeader(R.drawable.ic_plus, "Добавить событие", Modifier.fillMaxWidth())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionType.entries.forEach { item ->
                FilterChip(
                    selected = action == item,
                    onClick = { action = item },
                    label = { Text(item.title, maxLines = 1) },
                    leadingIcon = if (action == item) {
                        {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null
                )
            }
        }

        if (action == ActionType.TREATMENT) {
            OutlinedTextField(
                value = fertilizer,
                onValueChange = { fertilizer = it },
                label = { Text("Название удобрения / препарата") },
                placeholder = { Text("Например: Фитоспорин-М, Кемира Люкс") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = {
                    Icon(painter = painterResource(R.drawable.ic_flask), contentDescription = null, modifier = Modifier.size(18.dp))
                }
            )
        }

        if (action == ActionType.TREATMENT) {
            SectionHeader(
                R.drawable.ic_flask,
                "Что лучше для «${firstCrop?.name ?: "культуры"}» (офлайн)",
                Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "all" to "Все цели",
                    "growth" to "Для роста",
                    "pests" to "От вредителей",
                    "diseases" to "От болезней"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = treatmentFilter == key,
                        onClick = { treatmentFilter = key },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                treatments
                    .filter { treatmentFilter == "all" || it.purpose == treatmentFilter }
                    .forEach { tr ->
                        if (multiple) {
                            Text(
                                text = "«${crops.firstOrNull { it.id == tr.cropId }?.name ?: "Культура"}»",
                                color = SageLight,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        TreatmentCard(
                            treatment = tr,
                            onApply = {
                                fertilizer = it.product
                                notes = listOfNotNull(
                                    it.target.ifBlank { null },
                                    it.timing.ifBlank { null }
                                ).joinToString("; ")
                                notice = "Препарат и заметка подставлены в событие"
                            }
                        )
                    }
            }

            Button(
                onClick = {
                    val crop = firstCrop ?: return@Button
                    treatmentBusy = true
                    treatmentOutcome = null
                    scope.launch {
                        val res = container.searchRepository.searchTreatment(
                            crop,
                            container.prefs.region,
                            treatmentFilter
                        )
                        treatmentOutcome = res
                        treatmentBusy = false
                        if (res.error != null) notice = res.error
                    }
                },
                enabled = !treatmentBusy && firstCrop != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painter = painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (treatmentBusy) "Ищем..." else "Найти обработку в интернете")
            }
            treatmentOutcome?.let { res ->
                res.results.forEach { item ->
                    SearchResultCard(result = item, onOpenUrl = { openUrl(context, it) })
                }
            }
        }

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
                    painter = painterResource(R.drawable.ic_calendar),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = SagePrimary
                )
                Column(Modifier.weight(1f)) {
                    Text("Дата события", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                    Text(formatMillis(dateMillis), color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                }
                TextButton(onClick = { showDatePicker = true }) {
                    Text("Изменить")
                }
            }
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Заметка (необязательно)") },
            placeholder = { Text("Норма расхода, погода, результат") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3
        )

        Button(
            onClick = {
                if (selectedCropIds.isEmpty()) {
                    notice = "Сначала выберите культуру"
                    return@Button
                }
                val ids = selectedCropIds.toList()
                for (cropId in ids) {
                    container.db.addEvent(
                        GardenEvent(
                            cropId = cropId,
                            action = action.key,
                            fertilizer = fertilizer.trim(),
                            eventDate = formatIsoDate(dateMillis),
                            notes = notes.trim()
                        )
                    )
                }
                fertilizer = ""
                notes = ""
                notice = if (ids.size == 1) {
                    "Событие «${action.title}» сохранено в журнал"
                } else {
                    "Событие «${action.title}» сохранено для ${ids.size} культур"
                }
                refresh()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Сохранить событие")
        }

        notice?.let { MessageBanner(it) }

        if (calendar.isNotEmpty()) {
            SectionHeader(R.drawable.ic_info, "Рекомендуемые сроки (офлайн)", Modifier.fillMaxWidth())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NightSurface, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                calendar.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(color = NightSurfaceVariant)
                    if (multiple) {
                        Text(
                            text = "«${crops.firstOrNull { it.id == entry.cropId }?.name ?: "Культура"}»",
                            color = SageLight,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            painter = painterResource(actionIcon(entry.action)),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp).padding(top = 2.dp),
                            tint = SagePrimary
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${actionTitle(entry.action)} · ${formatMonths(entry.months)}",
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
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
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionHeader(
                R.drawable.ic_database,
                "Журнал: $journalLabel (${events.size})",
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                showAllEvents = !showAllEvents
                refresh()
            }) {
                Text(if (showAllEvents) "По культуре" else "Все")
            }
        }

        if (events.isEmpty()) {
            EmptyState(
                R.drawable.ic_calendar,
                "Событий пока нет",
                "Выберите действие, дату и нажмите «Сохранить событие»"
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                events.forEach { event ->
                    EventCard(
                        event = event,
                        cropName = crops.firstOrNull { it.id == event.cropId }?.name ?: "Культура",
                        onDelete = {
                            container.db.deleteEvent(event.id)
                            notice = "Событие удалено"
                            refresh()
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = dateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { dateMillis = it }
                    showDatePicker = false
                }) { Text("ОК") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Отмена") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showCropPicker) {
        val filtered = crops.filter {
            pickerFilter.isBlank() || it.name.contains(pickerFilter, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showCropPicker = false },
            title = { Text("Выберите культуры") },
            text = {
                Column {
                    Text(
                        "Можно отметить сразу несколько культур: одно событие будет добавлено каждой из них.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pickerFilter,
                        onValueChange = { pickerFilter = it },
                        label = { Text("Поиск") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selectedCropIds = crops.map { it.id }.toSet() }) {
                            Text("Выбрать все")
                        }
                        TextButton(onClick = { selectedCropIds = emptySet() }) {
                            Text("Сбросить")
                        }
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(filtered, key = { it.id }) { item ->
                            val checked = item.id in selectedCropIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCropIds = if (checked) selectedCropIds - item.id
                                        else selectedCropIds + item.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedCropIds = if (checked) selectedCropIds - item.id
                                        else selectedCropIds + item.id
                                    }
                                )
                                Text(item.name, color = TextPrimary, modifier = Modifier.weight(1f))
                                Text(
                                    categoryTitle(item.category),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCropPicker = false }) { Text("Готово") }
            },
            dismissButton = {
                TextButton(onClick = { showCropPicker = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun EventCard(
    event: GardenEvent,
    cropName: String,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = NightSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                painter = painterResource(actionIcon(event.action)),
                contentDescription = null,
                modifier = Modifier.size(22.dp).padding(top = 2.dp),
                tint = SagePrimary
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = actionTitle(event.action),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconLabel(
                    icon = R.drawable.ic_sprout,
                    text = "$cropName · ${formatDisplayDate(event.eventDate)}",
                    color = SageLight,
                    maxLines = 2
                )
                if (event.fertilizer.isNotBlank()) {
                    IconLabel(
                        icon = R.drawable.ic_flask,
                        text = "Удобрение / препарат: ${event.fertilizer}",
                        color = TextSecondary
                    )
                }
                if (event.notes.isNotBlank()) {
                    Text(event.notes, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "Удалить событие",
                    modifier = Modifier.size(20.dp),
                    tint = TextSecondary
                )
            }
        }
    }
}
