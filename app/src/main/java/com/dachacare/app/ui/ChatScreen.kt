package com.dachacare.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.ChatMessage
import com.dachacare.app.data.CompanionPlanner
import com.dachacare.app.data.PlotObject
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.theme.NightBackground
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64
import android.util.Base64 as AndroidBase64

private val QUICK_PROMPTS = listOf(
    "Что это на листе?",
    "Пятна на томатах — что делать?",
    "Кто съел рассаду?",
    "Что посадить рядом с томатом?"
)

private const val SYSTEM_PROMPT = """
Ты ИИ-агроном приложения DachaCare. Отвечай на русском языке, конкретно, спокойно и по делу.
Если приложено фото: сначала определи, что на нём изображено (культура, болезнь, вредитель, повреждение
или нераспознанный объект), перечисли видимые признаки, а затем дай пошаговый план устранения проблемы:
что сделать прямо сейчас, чем безопасно обработать (с alternatives и кратким порядком применения),
как не допустить повторения. Если фото нечёткое или диагноз неочевиден, честно укажи вероятные варианты
и что нужно уточнить, не выдумывай точный диагноз.
Учитывай регион и состав грядок пользователя, если они известны.
Пиши короткими абзацами и простыми списками, без таблиц и без лишних украшений.
Не рекомендуй опасные или запрещённые препараты; при работе с химией напоминай о средствах защиты.
"""

@Composable
fun ChatScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var input by remember { mutableStateOf("") }
    var attachedImage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var previewImage by remember { mutableStateOf<String?>(null) }
    var lastProvider by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        messages = withContext(Dispatchers.IO) { container.db.getChatMessages() }
    }
    LaunchedEffect(messages.size, busy) {
        if (messages.isNotEmpty() || busy) {
            runCatching { listState.animateScrollToItem(messages.size + if (busy) 1 else 0) }
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        error = null
        scope.launch(Dispatchers.IO) {
            val encoded = runCatching { encodeImage(context.contentResolver, uri, 1024) }
                .getOrElse {
                    withContext(Dispatchers.Main) { error = "Не удалось прочитать фото: ${it.message}" }
                    null
                }
            if (encoded != null) attachedImage = encoded
        }
    }

    fun send(textOverride: String? = null) {
        val text = (textOverride ?: input).trim()
        val image = attachedImage
        if ((text.isBlank() && image == null) || busy) return
        val userPrompt = text.ifBlank {
            "Определи, что изображено на фото, и подскажи, как устранить проблему или что это за растение."
        }
        val userMessage = ChatMessage(role = "user", text = userPrompt, imageBase64 = image.orEmpty())
        input = ""
        attachedImage = null
        error = null
        busy = true
        scope.launch {
            val id = withContext(Dispatchers.IO) { container.db.addChatMessage(userMessage) }
            messages = messages + userMessage.copy(id = id)
            val reply = withContext(Dispatchers.IO) {
                val garden = gardenContext(container)
                val fullPrompt = buildString {
                    append(userPrompt)
                    if (garden.isNotBlank()) {
                        append("\n\nКонтекст участка пользователя:\n$garden")
                    }
                }
                runCatching {
                    container.grok.ask(
                        prompt = fullPrompt,
                        system = SYSTEM_PROMPT.trimIndent(),
                        imageBase64 = image,
                        useWebSearch = true,
                        temperature = 0.3
                    )
                }
            }
            reply.onSuccess { result ->
                lastProvider = result.providerLabel
                val answer = result.text.ifBlank { "Не удалось получить ответ. Попробуйте ещё раз." }
                val citations = result.citations.filter { it.isNotBlank() }
                val body = if (citations.isEmpty()) answer else {
                    answer + "\n\nИсточники: " + citations.take(4).joinToString(", ")
                }
                val saved = withContext(Dispatchers.IO) {
                    ChatMessage(role = "assistant", text = body).let {
                        it.copy(id = container.db.addChatMessage(it))
                    }
                }
                messages = messages + saved
            }.onFailure { throwable ->
                error = "Ошибка ИИ: ${throwable.message ?: "проверьте подключение к интернету"}"
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(NightBackground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chat),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = SagePrimary
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "ИИ-агроном",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    lastProvider.ifBlank { "Groq · резерв pubex5 · фото и советы по уходу" },
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
            if (messages.isNotEmpty()) {
                IconButton(onClick = {
                    scope.launch(Dispatchers.IO) { container.db.clearChatMessages() }
                    messages = emptyList()
                    error = null
                }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = "Очистить чат",
                        tint = TextSecondary
                    )
                }
            }
        }
        HorizontalDivider(color = NightSurfaceVariant)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && !busy) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_leaf),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = SagePrimary
                        )
                        Text(
                            "Спросите про растения или пришлите фото",
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "ИИ определит болезнь, вредителя или культуру по снимку и подскажет, что делать.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                items(QUICK_PROMPTS) { prompt ->
                    TextButton(
                        onClick = { send(prompt) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            prompt,
                            color = SageLight,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { message ->
                MessageBubble(
                    message = message,
                    onOpenImage = { previewImage = it }
                )
            }
            if (busy) {
                item {
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = SagePrimary
                        )
                        Text("Анализирую...", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (error != null) {
            MessageBanner(
                text = error.orEmpty(),
                isError = true,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        attachedImage?.let { image ->
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    PhotoThumb(image, modifier = Modifier.size(64.dp), onOpen = { previewImage = image })
                    IconButton(
                        onClick = { attachedImage = null },
                        modifier = Modifier.align(Alignment.TopEnd).size(22.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Убрать фото",
                            tint = TextPrimary
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text("Фото прикреплено — ИИ рассмотрит его", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            IconButton(
                onClick = { pickPhoto.launch("image/*") },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_photo),
                    contentDescription = "Загрузить фото",
                    tint = SagePrimary
                )
            }
            Spacer(Modifier.width(4.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 140.dp),
                placeholder = { Text("Опишите проблему или прикрепите фото", color = TextSecondary) },
                shape = RoundedCornerShape(14.dp),
                maxLines = 4
            )
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = { send() },
                enabled = !busy && (input.isNotBlank() || attachedImage != null),
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (input.isNotBlank() || attachedImage != null) SagePrimary else NightSurfaceVariant)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_send),
                    contentDescription = "Отправить",
                    tint = if (input.isNotBlank() || attachedImage != null) NightBackground else TextSecondary
                )
            }
        }
    }

    previewImage?.let { image ->
        Dialog(onDismissRequest = { previewImage = null }) {
            val bitmap = remember(image) { decodeBase64Bitmap(image) }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NightSurface)
            ) {
                Column(Modifier.padding(12.dp)) {
                    if (bitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Фото из чата",
                            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { previewImage = null }) {
                            Text("Закрыть", color = SageLight)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onOpenImage: (String) -> Unit) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.88f),
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) Color(0xFF254235) else NightSurfaceVariant
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                if (message.imageBase64.isNotBlank()) {
                    PhotoThumb(
                        message.imageBase64,
                        modifier = Modifier.size(150.dp).padding(bottom = 8.dp),
                        onOpen = onOpenImage
                    )
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        color = if (isUser) SageLight else TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoThumb(
    base64: String,
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit
) {
    val bitmap = remember(base64) { decodeBase64Bitmap(base64) }
    Box(modifier = modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpen(base64) }) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Фотография растения",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(Modifier.fillMaxSize().background(NightSurface))
        }
    }
}

private fun decodeBase64Bitmap(base64: String): Bitmap? = runCatching {
    val bytes = AndroidBase64.decode(base64, AndroidBase64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

private fun encodeImage(
    resolver: android.content.ContentResolver,
    uri: Uri,
    maxDimension: Int
): String {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val size = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (size / sample > maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IllegalArgumentException("Пустое изображение")
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
    return Base64.getEncoder().encodeToString(out.toByteArray())
}

private fun gardenContext(container: AppContainer): String {
    val region = container.prefs.region
    val objects = container.db.getPlotObjects()
    if (objects.isEmpty() && region.isBlank()) return ""
    val crops = container.db.getAllCrops().associateBy { it.id }
    val plantings = container.db.getAllBedPlantings().groupBy { it.bedId }
    return buildString {
        if (region.isNotBlank()) append("Регион выращивания: $region.\n")
        for (obj in objects) {
            append("${obj.name} (${typeTitle(obj.type)}) ${CompanionPlanner.roundDim(obj.width)}×${CompanionPlanner.roundDim(obj.height)} м")
            if (obj.type == PlotObject.TYPE_BED) {
                val names = plantings[obj.id].orEmpty()
                    .mapNotNull { crops[it.cropId]?.name }
                    .distinct()
                if (names.isNotEmpty()) append(", посажено: ${names.joinToString(", ")}")
            }
            append(".\n")
        }
    }.trim()
}

private fun typeTitle(type: String): String = when (type) {
    PlotObject.TYPE_HOUSE -> "дом"
    PlotObject.TYPE_GREENHOUSE -> "теплица"
    else -> "грядка"
}
