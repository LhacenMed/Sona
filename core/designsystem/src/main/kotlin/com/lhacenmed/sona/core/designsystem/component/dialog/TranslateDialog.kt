package com.lhacenmed.sona.core.designsystem.component.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.actionButton
import java.util.Locale

/** [code]'s language in the user's own - "Spanish (Mexico)" from "es-MX" - the code itself where it has no name. */
fun displayLanguageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayName(Locale.getDefault()).takeIf { it.isNotBlank() && it != code }
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) } ?: code

/** The languages text can be translated into, as their codes: the device's and English first, then the rest by name. */
fun translatableLanguages(): List<String> {
    val first = listOf(Locale.getDefault().language, "en").distinct()
    val rest = Locale.getISOLanguages().filter { it !in first && displayLanguageName(it) != it }.sortedBy(::displayLanguageName)
    return first + rest
}

/**
 * Asks which language to translate into - the app's one way to: a subtitle, a song's lyrics, captions as a video
 * downloads. Every language that can be, but those in [excluded], the ones already there.
 */
@Composable
fun TranslateDialog(
    onTranslate: (language: String) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.translate_into),
    excluded: Set<String> = emptySet(),
) {
    val languages = remember(excluded) { translatableLanguages().filter { it !in excluded } }
    val cancelLabel = stringResource(R.string.confirmation_dialog_cancel)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = title,
        buttons = { actionButton(label = cancelLabel, onClick = onDismiss) },
    ) {
        // The dialog scrolls a long list itself.
        Column(modifier = Modifier.selectableGroup()) {
            languages.forEach { language ->
                SonaDialogOption(
                    label = displayLanguageName(language),
                    selected = false,
                    onClick = {
                        onTranslate(language)
                        onDismiss()
                    },
                )
            }
        }
    }
}
