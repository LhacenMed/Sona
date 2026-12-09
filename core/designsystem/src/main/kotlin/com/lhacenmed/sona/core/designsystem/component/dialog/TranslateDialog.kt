package com.lhacenmed.sona.core.designsystem.component.dialog

import android.icu.util.ULocale
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.TranslationLanguages
import java.text.Collator
import java.util.Locale

/** [code]'s language in the user's own - "Spanish (Mexico)" from "es-MX" - the code itself where it has no name. */
fun displayLanguageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayName(Locale.getDefault()).takeIf { it.isNotBlank() && it != code }
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) } ?: code

/** [code]'s language in its own - "español" for "es" - where it has a name of its own, else in the user's. */
fun nativeLanguageName(code: String): String {
    val locale = Locale.forLanguageTag(code)
    return locale.getDisplayName(locale).takeIf { it.isNotBlank() && it != code }?.replaceFirstChar { it.titlecase(locale) }
        ?: displayLanguageName(code)
}

/**
 * The languages text can be translated into - [TranslationLanguages], those the device has a name for - as their codes: the
 * device's own first, in its script, then the rest by their own names.
 */
fun translatableLanguages(): List<String> {
    val named = TranslationLanguages.filter { code ->
        val locale = Locale.forLanguageTag(code)
        locale.getDisplayLanguage(Locale.getDefault()).let { it.isNotBlank() && it != locale.language }
    }
    val device = ULocale.addLikelySubtags(ULocale.forLocale(Locale.getDefault()))
    val own = named.firstOrNull { code ->
        ULocale.addLikelySubtags(ULocale.forLanguageTag(code)).let { it.language == device.language && it.script == device.script }
    }
    val collator = Collator.getInstance()
    return listOfNotNull(own) + named.filter { it != own }.sortedWith(compareBy(collator, ::nativeLanguageName))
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
    val languages = remember(excluded) {
        translatableLanguages().filter { it !in excluded }.map { Triple(it, nativeLanguageName(it), displayLanguageName(it)) }
    }
    val query = rememberTextFieldState()
    val cancelLabel = stringResource(R.string.confirmation_dialog_cancel)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = SonaIcons.Translate,
        buttons = { actionButton(label = cancelLabel, onClick = onDismiss) },
    ) {
        OutlinedTextField(
            state = query,
            placeholder = { Text(stringResource(R.string.top_bar_search_hint)) },
            leadingIcon = { Icon(SonaIcons.Search, contentDescription = null) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
        val typed = query.text.trim()
        // Found by either name: its own, or the user's for it.
        val shown = languages.filter { (_, native, local) ->
            typed.isEmpty() || native.contains(typed, ignoreCase = true) || local.contains(typed, ignoreCase = true)
        }
        // The dialog scrolls a long list itself.
        Column(modifier = Modifier.selectableGroup()) {
            shown.forEach { (language, native, local) ->
                SonaDialogOption(
                    label = native,
                    // The user's own name for it beneath, where it reads differently.
                    summary = local.takeIf { !it.equals(native, ignoreCase = true) },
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
