package org.norviq.core.data.di

import javax.inject.Qualifier

/** The scope of work in this module that goes on whatever screen is open. The app's own is not visible from here. */
@Qualifier
internal annotation class DataScope
