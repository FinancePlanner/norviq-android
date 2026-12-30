package org.norviq.core.datastore

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.NowProvider
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.model.auth.OAuthProvider

private const val STARTED = 1_800_000_000L

class PendingOAuthFlowStoreTest {
    @get:Rule
    internal val fixture = StoreFileFixture("oauth_pending.preferences_pb")
    private var time = Instant.ofEpochSecond(STARTED)
    private val login =
        PendingOAuthFlow("flow-1", OAuthProvider.GOOGLE, "https://x/cb", Purpose.LOGIN, STARTED, true)
    private val link = PendingOAuthFlow("flow-2", OAuthProvider.X, "https://x/cb", Purpose.LINK, STARTED)

    private fun json(provider: String, purpose: String) =
        """{"flowId":"flow-1","provider":"$provider","redirectUri":"https://x/cb","purpose":"$purpose",""" +
            """"startedAtEpochSec":$STARTED}"""

    /** As a new process makes it. */
    private fun start(): PendingOAuthFlowStore =
        DataStorePendingOAuthFlowStore(fixture.openPreferences(OAUTH_PENDING), NowProvider { time }, fixture.log::add)

    private fun PendingOAuthFlowStore.saved(): PendingOAuthFlow? = fixture.run { load() }

    private fun save(flow: PendingOAuthFlow) {
        val store = start()
        fixture.run { store.save(flow) }
    }

    private fun saveText(text: String) {
        val file = fixture.openPreferences(OAUTH_PENDING)
        fixture.run { file.edit { it[stringPreferencesKey("flow")] = text } }
    }

    @Test
    fun theLastFlowIsThereInTheNextProcess() {
        assertNull(start().saved())
        listOf(login, link).forEach {
            save(it)

            assertEquals(it, start().saved())
        }
        assertFalse("Not from the questionnaire unless it says so", link.fromQuestionnaire)
    }

    @Test
    fun theIdOfAFlowIsNotPrinted() {
        assertEquals(
            "PendingOAuthFlow(flowId=***, provider=X, redirectUri=https://x/cb, purpose=LINK, " +
                "startedAtEpochSec=$STARTED, fromQuestionnaire=false)",
            link.toString()
        )
    }

    @Test
    fun aFlowIsForgotten() {
        save(login)
        val store = start()
        fixture.run { store.clear() }

        assertNull(store.saved())
        assertNull(start().saved())
    }

    @Test
    fun aFlowIsOverAfterTenMinutes() {
        save(login)
        val store = start()

        listOf(0L to login, 599L to login, 600L to login, 601L to null).forEach { (age, flow) ->
            time = Instant.ofEpochSecond(STARTED + age)
            assertEquals("$age s", flow, store.saved())
        }
    }

    /** Or it would never be over once the clock has been set back. */
    @Test
    fun aFlowFromTheFutureIsNone() {
        save(login)
        val store = start()

        listOf(1L to login, 59L to login, 60L to login, 61L to null, 86_400L to null).forEach { (ahead, flow) ->
            time = Instant.ofEpochSecond(STARTED - ahead)
            assertEquals("$ahead s", flow, store.saved())
        }
    }

    @Test
    fun whatIsNoFlowIsNone() {
        saveText(json(provider = "x", purpose = "LINK"))
        assertEquals("As it should be", link.copy(flowId = "flow-1"), start().saved())

        listOf(
            "",
            "flow-1",
            "{}",
            json(provider = "meta", purpose = "LOGIN"),
            json(provider = "x", purpose = "BUY")
        ).forEach { text ->
            saveText(text)
            fixture.log.clear()

            assertNull(text, start().saved())

            assertEquals(text, 1, fixture.log.size)
            assertFalse(fixture.log.single(), "flow-1" in fixture.log.single())
        }
        save(login)
        assertEquals(login, start().saved())
    }

    @Test
    fun aDamagedFileHasNoFlowAndCanBeWrittenAgain() {
        fixture.damage()
        assertNull(start().saved())
        assertEquals(listOf("oauth_pending damaged: androidx.datastore.core.CorruptionException"), fixture.log)

        save(link)
        assertEquals(link, start().saved())
    }

    @Test
    fun aFileThatCannotBeReadHasNoFlowThisTime() {
        save(login)
        val store = start()

        fixture.whileUnreadable {
            assertNull(store.saved())
            assertThrows(IOException::class.java) { fixture.run { store.save(link) } }
        }

        assertEquals(listOf("oauth_pending not read: java.io.IOException"), fixture.log)
        assertEquals(login, store.saved())
    }
}
