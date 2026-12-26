package org.norviq.app.ui

import androidx.annotation.DrawableRes
import org.norviq.app.R
import org.norviq.core.navigation.AppTab
import org.norviq.core.navigation.HubIcon

// Material Symbols, outlined: the ones closest to the SF Symbols of iOS.

@get:DrawableRes
internal val AppTab.icon: Int
    get() = when (this) {
        AppTab.TODAY -> R.drawable.app_ic_sunny
        AppTab.MONEY -> R.drawable.app_ic_credit_card
        AppTab.WEALTH -> R.drawable.app_ic_trending_up
        AppTab.PLAN -> R.drawable.app_ic_target
        AppTab.MORE -> R.drawable.app_ic_pending
    }

@get:DrawableRes
internal val HubIcon.drawable: Int
    get() = when (this) {
        HubIcon.GROUPS -> R.drawable.app_ic_forum
        HubIcon.FRIENDS -> R.drawable.app_ic_group
        HubIcon.BOARDS -> R.drawable.app_ic_chat
        HubIcon.MARKET_BRIEF -> R.drawable.app_ic_newspaper
        HubIcon.MARKETS -> R.drawable.app_ic_grid_on
        HubIcon.ECONOMY -> R.drawable.app_ic_bar_chart
        HubIcon.INSIGHTS -> R.drawable.app_ic_auto_awesome
        HubIcon.REPORTS -> R.drawable.app_ic_summarize
        HubIcon.CHART_BUILDER -> R.drawable.app_ic_show_chart
        HubIcon.BROKERS -> R.drawable.app_ic_swap_horiz
        HubIcon.SETTINGS -> R.drawable.app_ic_settings
        HubIcon.GOALS -> R.drawable.app_ic_flag
        HubIcon.NET_WORTH_FORECAST -> R.drawable.app_ic_trending_up
        HubIcon.RETIREMENT -> R.drawable.app_ic_beach_access
        HubIcon.SCENARIOS -> R.drawable.app_ic_call_split
        HubIcon.SIMULATOR -> R.drawable.app_ic_tune
        HubIcon.GROW -> R.drawable.app_ic_eco
        HubIcon.TOOLS -> R.drawable.app_ic_handyman
        HubIcon.TAX -> R.drawable.app_ic_account_balance
        HubIcon.TERMINAL_SIZING -> R.drawable.app_ic_my_location
    }
