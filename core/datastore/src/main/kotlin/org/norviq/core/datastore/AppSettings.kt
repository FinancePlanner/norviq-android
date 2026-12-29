package org.norviq.core.datastore

import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance

/** What the user chose, or the default where they have not. */
data class AppSettings(val language: AppLanguage, val appearance: Appearance, val environment: AppEnvironment)
