package org.norviq.core.common

/** The API the app talks to. */
enum class AppEnvironment(val apiBaseUrl: String) {
    /** The development machine, as seen from the Android emulator. */
    LOCAL("http://10.0.2.2:8080"),
    STAGING("https://norviq-api-staging.tail562587.ts.net"),
    PRODUCTION("https://api.norviq.org");

    companion object {
        /**
         * The environment for a build of [buildType], given the name ([saved]) the user last chose, if any.
         * Only `debug` and `beta` builds can leave production.
         */
        fun resolve(buildType: String, saved: String?): AppEnvironment {
            val default = when (buildType) {
                "debug" -> LOCAL
                "beta" -> PRODUCTION
                else -> return PRODUCTION
            }
            return entries.firstOrNull { it.name == saved } ?: default
        }
    }
}
