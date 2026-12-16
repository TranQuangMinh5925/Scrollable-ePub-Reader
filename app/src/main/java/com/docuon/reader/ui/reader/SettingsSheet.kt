package com.docuon.reader.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docuon.reader.R
import com.docuon.reader.data.SettingsStore
import com.docuon.reader.epub.ReaderStyle
import com.docuon.reader.epub.ReaderTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    style: ReaderStyle,
    onStyleChange: (ReaderStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(R.string.font_size_label))
                Text(
                    text = "${style.fontSizePx} px",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = style.fontSizePx.toFloat(),
                onValueChange = { onStyleChange(style.copy(fontSizePx = it.roundToInt())) },
                valueRange = SettingsStore.MIN_FONT_SIZE.toFloat()..SettingsStore.MAX_FONT_SIZE.toFloat(),
                steps = SettingsStore.MAX_FONT_SIZE - SettingsStore.MIN_FONT_SIZE - 1,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(R.string.line_height_label))
                Text(
                    text = String.format("%.1f", style.lineHeight),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = style.lineHeight,
                onValueChange = { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    onStyleChange(style.copy(lineHeight = snapped))
                },
                valueRange = SettingsStore.MIN_LINE_HEIGHT..SettingsStore.MAX_LINE_HEIGHT,
                steps = 8,
            )

            Spacer(modifier = Modifier.height(12.dp))
            Text(text = stringResource(R.string.theme_label))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val options = listOf(
                    ReaderTheme.LIGHT to stringResource(R.string.theme_light),
                    ReaderTheme.SEPIA to stringResource(R.string.theme_sepia),
                    ReaderTheme.DARK to stringResource(R.string.theme_dark),
                )
                options.forEach { (theme, label) ->
                    FilterChip(
                        selected = style.theme == theme,
                        onClick = { onStyleChange(style.copy(theme = theme)) },
                        label = { Text(label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
