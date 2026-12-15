package com.arwen.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arwen.core.database.preferences.ReaderTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderAppearanceBottomSheet(
    currentTheme: ReaderTheme,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    useSerifFont: Boolean,
    onSelectTheme: (ReaderTheme) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onChangeLineHeight: (Float) -> Unit,
    onToggleSerif: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Aspetto testo e tema lettura",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            HorizontalDivider()

            Text(
                text = "Tema pagina",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = theme == currentTheme,
                        onClick = { onSelectTheme(theme) },
                        label = { Text(theme.label) },
                    )
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Dimensione testo", style = MaterialTheme.typography.labelLarge)
                    Text("${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = fontSizeSp,
                    onValueChange = onChangeFontSize,
                    valueRange = 15f..24f,
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Interlinea", style = MaterialTheme.typography.labelLarge)
                    Text(
                        String.format(Locale.ITALIAN, "%.2fx", lineHeightMultiplier),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = lineHeightMultiplier,
                    onValueChange = onChangeLineHeight,
                    valueRange = 1.3f..1.8f,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Font Serif editoriale",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (useSerifFont) "Attivo (stile libro cartaceo)" else "Disattivo (Sans-Serif)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = useSerifFont,
                    onCheckedChange = { onToggleSerif() },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
