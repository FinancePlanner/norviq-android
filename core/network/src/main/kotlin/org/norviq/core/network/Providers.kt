package org.norviq.core.network

import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage

/**
 * The language the user reads the app in, asked for on every call. It answers at once and never throws: this
 * runs on OkHttp's thread, where an exception ends the app.
 */
interface LanguageProvider {
    fun current(): AppLanguage
}

/** The API the app talks to, asked for on every call. It answers at once and never throws. */
interface EnvironmentProvider {
    fun current(): AppEnvironment
}
