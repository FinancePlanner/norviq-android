package org.norviq.core.designsystem.component

/**
 * The ranges a chart can show, by the one name each has in the app. The names are not translated. Every API has its
 * own values for them, and a chart offers only what its API serves.
 */
enum class ChartRange(val title: String) {
    ONE_DAY("1D"),
    ONE_WEEK("1W"),
    ONE_MONTH("1M"),
    THREE_MONTHS("3M"),
    YTD("YTD"),
    ONE_YEAR("1Y"),
    FIVE_YEARS("5Y"),
    ALL("ALL");

    companion object {
        /** Portfolio and net worth. YTD waits for the API to serve it. */
        val PORTFOLIO = listOf(ONE_WEEK, ONE_MONTH, THREE_MONTHS, ONE_YEAR, ALL)
        val STOCK = listOf(ONE_DAY, ONE_WEEK, ONE_MONTH, THREE_MONTHS, ONE_YEAR, FIVE_YEARS)
        val CRYPTO = listOf(ONE_DAY, ONE_WEEK, ONE_MONTH, THREE_MONTHS, YTD, ONE_YEAR, ALL)
    }
}
