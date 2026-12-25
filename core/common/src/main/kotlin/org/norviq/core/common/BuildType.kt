package org.norviq.core.common

import javax.inject.Qualifier

/**
 * The build type of the app, `BuildConfig.BUILD_TYPE` in `:app`, which has to provide it. A library must not use its
 * own: that is the type it was built with, and the app may use another variant of it.
 */
@Qualifier
annotation class BuildType
