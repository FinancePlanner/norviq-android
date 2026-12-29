package org.norviq.core.common

/**
 * An error whose message may hold what a crash report must not, such as the words of a server. Reports say [report] in
 * its place, wherever the message turns up.
 */
interface SafeToReport {
    /** What happened, in words of our own. */
    val report: String
}
