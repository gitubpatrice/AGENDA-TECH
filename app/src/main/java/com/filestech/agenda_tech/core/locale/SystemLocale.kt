package com.filestech.agenda_tech.core.locale

import android.content.Context
import androidx.core.app.LocaleManagerCompat
import java.util.Locale

/**
 * The locale of the phone itself — its first language and region — whatever language the app is shown in.
 *
 * It decides the first day of the week when that setting says "automatic": a week starts on the day the
 * phone's region says, not on the one of the app's language. The app's own locale follows its language: on a
 * phone set to Serbian (Serbia) then English (US), Android puts the English it finds in the app first, and
 * "automatic" gave a Sunday.
 *
 * Asked of [LocaleManagerCompat] and not of `Resources.getSystem()`: on Android 13 and later the latter
 * holds the language chosen for this app too, ahead of the phone's (measured on Android 14, the app set to
 * English on that same phone: Sunday again).
 */
fun systemLocale(context: Context): Locale =
    LocaleManagerCompat.getSystemLocales(context)[0]
        ?: context.resources.configuration.locales[0]
        ?: Locale.getDefault()
