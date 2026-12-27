package com.visionmate.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.visionmate.model.AppLanguage

@Composable
internal fun LanguagePicker(language: AppLanguage, tag: String, onSelect: (AppLanguage) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val option: @Composable (AppLanguage, Modifier) -> Unit = { lang, modifier ->
            val selected = lang == language
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier,
            ) {
                Box(
                    Modifier.testTag("${tag}_lang_${lang.code}")
                        .selectable(selected, role = Role.RadioButton) { onSelect(lang) }
                        .heightIn(min = 54.dp).padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(lang.nativeLabel, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (maxWidth < 260.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { option(it, Modifier.fillMaxWidth()) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppLanguage.entries.forEach { option(it, Modifier.weight(1f)) }
            }
        }
    }
}
