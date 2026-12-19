package com.filestech.agenda_tech.ui.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import timber.log.Timber

/*
 * The pages of Android's settings that are about this app.
 *
 * Not every manufacturer has them all. Without a way round the tap would do nothing, and the user would
 * conclude the feature is broken: the app's own page is opened instead, one tap away from the others.
 */

fun openAppNotificationSettings(context: Context) = openSettings(
    context,
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun openAppLanguageSettings(context: Context) =
    openSettings(context, Intent(Settings.ACTION_APP_LOCALE_SETTINGS, thisApp(context)))

/** Where a permission Android no longer asks for can still be granted. */
fun openAppDetails(context: Context) = openSettings(context, appDetails(context))

private fun openSettings(context: Context, page: Intent) {
    runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { context.startActivity(appDetails(context)) }
        .onFailure { Timber.w(it, "SystemSettings: no page answered") }
}

private fun appDetails(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, thisApp(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private fun thisApp(context: Context): Uri = Uri.fromParts("package", context.packageName, null)
