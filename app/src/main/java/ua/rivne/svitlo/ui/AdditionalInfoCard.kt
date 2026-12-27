package ua.rivne.svitlo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.rivne.svitlo.data.ExtraInfo
import ua.rivne.svitlo.data.InfoLink

@Composable
fun AdditionalInfoCard(
    state: UiState,
    onSearchAddress: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val info: ExtraInfo = state.payload?.extraInfo ?: ExtraInfo()
    val plannedLinks = (
        info.plannedWorksLinks + InfoLink("Планові відключення на сайті Рівнеобленерго", "https://www.roe.vsei.ua/planovi-vidklyuchennya")
    ).distinctBy { it.url }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "ГАВ та планові роботи",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Графік погодинних відключень не враховує аварійні відключення (ГАВ), які оголошує НЕК «Укренерго», та планові ремонтні роботи. Перевіряйте окремі повідомлення Рівнеобленерго.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        Text(
            text = "Аварійні відключення (ГАВ):",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        if (info.gavLinks.isNotEmpty()) {
            info.gavLinks.forEach { link -> LinkRow(link.title, link.url, onOpenUrl) }
        } else {
            Text(
                text = "Актуальні графіки ГАВ публікуються окремо на офіційному сайті Рівнеобленерго.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Планові відключення:",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        plannedLinks.forEach { link -> LinkRow(link.title, link.url, onOpenUrl) }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        Spacer(Modifier.height(12.dp))

        Text(
            text = "Довідник адрес",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Дізнайтеся свою чергу за вулицею та номером будинку за офіційными PDF-довідниками Рівнеобленерго.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
            onClick = onSearchAddress,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Знайти чергу за адресою")
        }
        if (info.addressDirectoryLinks.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            info.addressDirectoryLinks.forEach { link ->
                LinkRow("PDF: ${link.title}", link.url, onOpenUrl)
            }
        }
    }
}

@Composable
private fun LinkRow(title: String, url: String, onOpenUrl: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenUrl(url) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Відкрити посилання",
            tint = MaterialTheme.colorScheme.primary
        )
    }
}