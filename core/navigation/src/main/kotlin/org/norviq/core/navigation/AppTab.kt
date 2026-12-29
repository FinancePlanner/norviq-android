package org.norviq.core.navigation

import androidx.annotation.StringRes
import org.norviq.core.ui.R

/** The five tabs, in the order they are shown. */
enum class AppTab(@StringRes val title: Int) {
    TODAY(R.string.today),
    MONEY(R.string.money),
    WEALTH(R.string.wealth),
    PLAN(R.string.plan),
    MORE(R.string.more)
}
