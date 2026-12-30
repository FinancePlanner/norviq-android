package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.norviq.core.common.NowProvider
import org.norviq.core.model.auth.OAuthProvider

/** The name of the file, and what a log calls it. */
internal const val OAUTH_PENDING = "oauth_pending"

/** The server keeps a flow for as long. */
private const val MAX_AGE_SECONDS = 600L

/** A clock that is corrected by no more than this while the user is away does not end the flow. */
private const val MAX_AHEAD_SECONDS = 60L

/** A sign-in with a provider, or linking one, that the user has left the app for. The server keeps its secrets. */
@Serializable
data class PendingOAuthFlow(
    val flowId: String,
    val provider: OAuthProvider,
    val redirectUri: String,
    val purpose: Purpose,
    val startedAtEpochSec: Long,
    val fromQuestionnaire: Boolean = false
) {
    enum class Purpose { LOGIN, LINK }

    override fun toString(): String = "PendingOAuthFlow(flowId=***, provider=$provider, redirectUri=$redirectUri, " +
        "purpose=$purpose, startedAtEpochSec=$startedAtEpochSec, fromQuestionnaire=$fromQuestionnaire)"
}

/**
 * Keeps the one flow that is under way, so that it can end in another process than it began in.
 *
 * If the file is damaged, cannot be read this time, or holds something else than a flow, there is none: the user starts
 * again. A damaged file starts again empty, any other stays as it is until the next [save]. [load] never throws.
 * [save] and [clear] throw an [java.io.IOException] if the change could not be saved.
 */
interface PendingOAuthFlowStore {
    /** Takes the place of the flow before. */
    suspend fun save(flow: PendingOAuthFlow)

    /** Null if there is none, or it began more than 600 seconds ago, or would begin more than 60 seconds from now. */
    suspend fun load(): PendingOAuthFlow?

    suspend fun clear()
}

internal class DataStorePendingOAuthFlowStore(
    private val store: DataStore<Preferences>,
    private val now: NowProvider,
    private val log: (String) -> Unit
) : PendingOAuthFlowStore {
    override suspend fun save(flow: PendingOAuthFlow) {
        store.edit { it[FLOW] = Json.encodeToString(flow) }
    }

    override suspend fun load(): PendingOAuthFlow? = store.savedOrNothing(OAUTH_PENDING, log)[FLOW]
        ?.let(::flowFrom)
        ?.takeIf {
            val time = now.now().epochSecond
            it.startedAtEpochSec in time - MAX_AGE_SECONDS..time + MAX_AHEAD_SECONDS
        }

    override suspend fun clear() {
        store.edit { it -= FLOW }
    }

    private fun flowFrom(text: String): PendingOAuthFlow? = try {
        Json.decodeFromString<PendingOAuthFlow>(text)
    } catch (e: SerializationException) {
        // The class alone: the message quotes the text.
        log("$OAUTH_PENDING has no flow in it: ${e.javaClass.name}")
        null
    }
}

private val FLOW = stringPreferencesKey("flow")
