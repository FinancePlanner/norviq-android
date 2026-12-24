package org.norviq.core.network

import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage

/** The language the user reads the app in, asked for on every call. */
interface LanguageProvider {
    fun current(): AppLanguage
}

/** The API the app talks to, asked for on every call. */
interface EnvironmentProvider {
    fun current(): AppEnvironment
}
