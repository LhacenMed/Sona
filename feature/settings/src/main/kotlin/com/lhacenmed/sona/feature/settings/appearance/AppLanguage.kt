package com.lhacenmed.sona.feature.settings.appearance

import android.annotation.SuppressLint
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

/**
 * The languages the app is in, each named in itself and sorted so: the list the build generates from the translations it
 * holds - see the app's `generateLocaleConfig` - so a translation added is a language offered, with nothing to list by hand.
 */
// The generated list's name is the build's, not a resource of any module's own: it is looked up by name.
@SuppressLint("DiscouragedApi")
internal fun appLanguages(context: Context): List<Locale> {
    val id = context.resources.getIdentifier("_generated_res_locale_config", "xml", context.packageName)
    if (id == 0) return emptyList()
    val parser = context.resources.getXml(id)
    val languages = buildList {
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                add(Locale.forLanguageTag(parser.getAttributeValue(ANDROID_NAMESPACE, "name")))
            }
        }
    }
    parser.close()
    return languages.sortedBy { languages.nameOf(it) }
}

/** The language picked for the app - null while it follows the system's. */
internal fun pickedAppLanguage(): Locale? = AppCompatDelegate.getApplicationLocales()[0]

/** Has the app read in [language] from now on - the system's while null - every screen redrawn in it at once. */
internal fun pickAppLanguage(language: Locale?) {
    AppCompatDelegate.setApplicationLocales(
        language?.let { LocaleListCompat.forLanguageTags(it.toLanguageTag()) } ?: LocaleListCompat.getEmptyLocaleList(),
    )
}

/**
 * [this] - one of [languages] - as the device already uses it, where one of [system] reads in this same translation:
 * Arabic as Egypt's on a phone set to Egypt's. Its dates and numbers stay the device's, and picking the language the app
 * already reads in changes nothing, so redraws nothing.
 */
internal fun Locale.inRegionOf(system: List<Locale>, languages: List<Locale>): Locale =
    system.firstOrNull { languages.bestMatchOf(it) == this } ?: this

/** Which of [this] - the app's languages - reads [wanted]: the same in its region where there is one, else in any. */
internal fun List<Locale>.bestMatchOf(wanted: Locale): Locale? {
    val sameLanguage = filter { it.language == wanted.language }
    return sameLanguage.firstOrNull { it.country == wanted.country } ?: sameLanguage.firstOrNull()
}

/** Where Sona is translated, for a language it is not in yet - see docs/TRANSLATING.md. */
internal const val TRANSLATE_URL = "https://translate.codeberg.org/projects/sona/"

/** The device's languages, in the user's order - those Android sets, whatever language the app has picked. */
internal fun systemLanguages(context: Context): List<Locale> {
    val locales = LocaleManagerCompat.getSystemLocales(context)
    return List(locales.size()) { locales[it]!! }
}

/**
 * The device's language the app is in while it follows the system, as Android chooses its resources: the first of
 * [system] it is translated into - in that region where it has one, else in any. Null where it is in none of them: the
 * app then reads in English, its own, which is none of the device's.
 */
// shortcut: matches by language and region only, not by script (zh-Hans/zh-Hant); add scripts with a Chinese translation.
internal fun followedLanguage(system: List<Locale>, languages: List<Locale>): Locale? =
    system.firstNotNullOfOrNull { languages.bestMatchOf(it) }


/** [language]'s name in itself, its region named only where [this] offers that language in another region too. */
internal fun List<Locale>.nameOf(language: Locale): String =
    (if (count { it.language == language.language } > 1) language else Locale.forLanguageTag(language.language)).nativeName()

/** [this] language's name in itself: "Français", "العربية". */
internal fun Locale.nativeName(): String = getDisplayName(this).replaceFirstChar { it.titlecase(this) }
