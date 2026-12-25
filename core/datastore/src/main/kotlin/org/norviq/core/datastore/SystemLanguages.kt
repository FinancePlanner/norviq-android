package org.norviq.core.datastore

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import java.util.Locale

/** What Android itself knows about languages. */
internal interface SystemLanguages {
    /** The first language of the phone. */
    val phone: Locale

    /**
     * The language Android keeps for this app, which the user can also change in Android's settings. Null while the app
     * follows the phone.
     */
    var choice: Locale?

    /** Whether there is a [choice] at all. Android 13 is the first version with one. */
    val keepsAChoice: Boolean
}

internal fun systemLanguagesOf(context: Context): SystemLanguages =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        PerAppLanguages(context.getSystemService(LocaleManager::class.java))
    } else {
        PhoneLanguage
    }

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class PerAppLanguages(private val manager: LocaleManager) : SystemLanguages {
    // Not Locale.getDefault(), which is the choice for this app if there is one.
    override val phone: Locale get() = manager.systemLocales[0]

    override var choice: Locale?
        get() = manager.applicationLocales.takeUnless { it.isEmpty }?.get(0)
        set(locale) {
            manager.applicationLocales = if (locale == null) LocaleList.getEmptyLocaleList() else LocaleList(locale)
        }

    override val keepsAChoice = true
}

private object PhoneLanguage : SystemLanguages {
    override val phone: Locale get() = Locale.getDefault()

    override var choice: Locale? = null
        set(_) = error("Android keeps no language for an app before 13")

    override val keepsAChoice = false
}
