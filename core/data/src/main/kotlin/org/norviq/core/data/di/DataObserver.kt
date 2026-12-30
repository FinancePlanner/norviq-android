package org.norviq.core.data.di

import javax.inject.Qualifier

/** An observer of the session that is of this module. The app is given all of them as one, `DataObservers`. */
@Qualifier
internal annotation class DataObserver
