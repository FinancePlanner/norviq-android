package org.norviq.core.data.di

import javax.inject.Qualifier

/**
 * The title of the question that opens the lock, as a `() -> String`: the texts are not visible here, so the app
 * provides it.
 */
@Qualifier
annotation class UnlockPromptTitle
