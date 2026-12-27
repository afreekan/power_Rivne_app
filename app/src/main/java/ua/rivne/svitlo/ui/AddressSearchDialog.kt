package ua.rivne.svitlo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ua.rivne.svitlo.data.AddressDirectoryParser
import ua.rivne.svitlo.data.AddressEntry
import ua.rivne.svitlo.data.AddressSearchResult
import ua.rivne.svitlo.data.InfoLink
import ua.rivne.svitlo.data.ScheduleRepository

@Composable
fun AddressSearchDialog(
    viewModel: ScheduleViewModel,
    initialLinks: List<InfoLink>,
    onDismiss: () -> Unit,
    onSelectQueue: (String) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<AddressEntry>>(emptyList()) }
    var links by remember { mutableStateOf(initialLinks) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var warning by remember { mutableStateOf<String?>(null) }
    var updatedAt by remember { mutableStateOf("") }
    var fromCache by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var started by remember { mutableStateOf(false) }

    fun load(force: Boolean) {
        if (loading) return
        scope.launch {
            loading = true
            error = null
            warning = null
            try {
                var currentLinks = links
                if (currentLinks.isEmpty()) {
                    currentLinks = viewModel.fetchOfficialExtraInfo().addressDirectoryLinks
                    links = currentLinks
                }
                if (currentLinks.isEmpty()) {
                    error = "Не вдалося знайти офіційні PDF-довідники. Перевірте з’єднання або відкрийте сайт Рівнеобленерго вручну."
                } else {
                    val result = viewModel.loadAddressDirectory(currentLinks, force)
                    entries = result.entries
                    updatedAt = result.updatedAt
                    fromCache = result.fromCache
                    warning = result.warning
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.take(220) ?: "Не вдалося завантажити довідник"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            load(false)
        }
    }

    val outcome = remember(entries, query) { AddressDirectoryParser.search(entries, query) }
    val trimmedQuery = query.trim()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Пошук черги за адресою",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Закрити")
                        }
                    }
                }
                item {
                    Text(
                        text = "Пошук виконується на пристрої за офіційними PDF-довідниками Рівнеобленерго (місто Рівне та Рівненська область).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Вулиця та номер будинку") },
                        placeholder = { Text("напр., Соборна 348 або Кулика і Гудачека 44") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Очистити")
                                }
                            }
                        }
                    )
                }
                if (loading) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Завантаження та розбір PDF-довідників…",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                error?.let { message ->
                    item {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                warning?.let { message ->
                    item {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (!loading && entries.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = buildString {
                                    append("Довідник: ").append(entries.size).append(" записів")
                                    if (fromCache) append(" • з кешу")
                                    if (updatedAt.isNotBlank()) append(" • оновлено ").append(updatedAt)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { load(true) }) {
                                Text("Оновити")
                            }
                        }
                    }
                }
                if (!loading && entries.isEmpty() && error != null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { load(true) }) {
                                Text("Спробувати ще раз")
                            }
                            TextButton(onClick = { onOpenUrl(ScheduleRepository.OFFICIAL_URL) }) {
                                Text("Відкрити сайт")
                            }
                        }
                    }
                }
                if (trimmedQuery.isNotEmpty() && entries.isNotEmpty() && !loading) {
                    val summary = when {
                        outcome.results.isEmpty() ->
                            "Нічого не знайдено. Спробуйте іншу назву вулиці або перевірте написання."

                        outcome.houseMatched ->
                            "Знайдено за адресою: ${outcome.parsedStreet}, ${outcome.parsedHouse} — збігів: ${outcome.totalMatches}."

                        outcome.parsedHouse != null ->
                            "Будинок «${outcome.parsedHouse}» не знайдено — показано варіанти для вулиці «${outcome.parsedStreet}» (${outcome.totalMatches})."

                        else ->
                            "Знайдено варіантів: ${outcome.totalMatches}. Уточніть номер будинку, якщо потрібно."
                    }
                    item {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    itemsIndexed(outcome.results) { _, result ->
                        AddressResultRow(
                            result = result,
                            onSelect = {
                                onSelectQueue(result.entry.queue)
                                onDismiss()
                            }
                        )
                    }
                    if (outcome.totalMatches > outcome.results.size) {
                        item {
                            Text(
                                text = "Показано перші ${outcome.results.size} із ${outcome.totalMatches}. Уточніть запит (додайте номер будинку), щоб звузити пошук.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Закрити")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressResultRow(
    result: AddressSearchResult,
    onSelect: () -> Unit
) {
    val entry = result.entry
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.address,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val location = listOf(entry.locality, entry.community)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" • ")
                if (location.isNotEmpty()) {
                    Text(
                        text = location,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Черга ${entry.queue}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}