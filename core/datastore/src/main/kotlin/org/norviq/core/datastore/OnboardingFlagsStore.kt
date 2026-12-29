package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey

/** The name of the file, and what a log calls it. */
internal const val ONBOARDING_FLAGS = "onboarding_flags"

/**
 * How far each account has come with the first steps, as this phone knows it. A sign-out leaves all of it.
 *
 * An import is found by the user id as it is given. For the questionnaire the id is trimmed, and an email is trimmed
 * and in lower case. For a blank one every answer is no, and nothing is saved.
 *
 * If the file is damaged, or cannot be read this time, every answer is no: the import is offered again, and nobody has
 * to answer the questionnaire. A damaged file starts again empty, the other one stays as it is. No question throws.
 * Every change throws an [java.io.IOException] if it could not be saved.
 */
interface OnboardingFlagsStore {
    suspend fun hasCompletedInitialImport(userId: String): Boolean

    suspend fun markInitialImportCompleted(userId: String)

    suspend fun hasCompletedQuestionnaire(userId: String): Boolean

    /** It is not required any more either. */
    suspend fun markQuestionnaireCompleted(userId: String)

    suspend fun requiresQuestionnaire(userId: String): Boolean

    /** Changes nothing for a user who has completed it. */
    suspend fun markQuestionnaireRequired(userId: String)

    /** Somebody signed up with this [email] and has not signed in yet. */
    suspend fun markPendingSignup(email: String)

    suspend fun hasPendingSignup(email: String): Boolean

    suspend fun clearPendingSignup(email: String)

    /** Forgets the import of every user. For the tests of a debug build only. */
    suspend fun clearInitialImport()
}

internal class DataStoreOnboardingFlagsStore(
    private val store: DataStore<Preferences>,
    private val log: (String) -> Unit
) : OnboardingFlagsStore {
    private suspend fun saved() = store.savedOrNothing(ONBOARDING_FLAGS, log)

    override suspend fun hasCompletedInitialImport(userId: String) = saved().has(IMPORTED, userId)

    override suspend fun markInitialImportCompleted(userId: String) = store.change(userId) { it.add(IMPORTED, userId) }

    override suspend fun hasCompletedQuestionnaire(userId: String) = saved().has(COMPLETED, userId.trim())

    override suspend fun markQuestionnaireCompleted(userId: String) = store.change(userId) {
        it.add(COMPLETED, userId.trim())
        it.drop(REQUIRED, userId.trim())
    }

    override suspend fun requiresQuestionnaire(userId: String) = saved().let {
        it.has(REQUIRED, userId.trim()) && !it.has(COMPLETED, userId.trim())
    }

    override suspend fun markQuestionnaireRequired(userId: String) = store.change(userId) {
        if (!it.has(COMPLETED, userId.trim())) it.add(REQUIRED, userId.trim())
    }

    override suspend fun markPendingSignup(email: String) = store.change(email) { it.add(SIGNUPS, normalized(email)) }

    override suspend fun hasPendingSignup(email: String) = saved().has(SIGNUPS, normalized(email))

    override suspend fun clearPendingSignup(email: String) = store.change(email) { it.drop(SIGNUPS, normalized(email)) }

    override suspend fun clearInitialImport() {
        store.edit { it -= IMPORTED }
    }
}

private val IMPORTED = stringSetPreferencesKey("initial_stock_import_user_ids")
private val COMPLETED = stringSetPreferencesKey("onboarding_questionnaire_completed_user_ids")
private val REQUIRED = stringSetPreferencesKey("onboarding_questionnaire_required_user_ids")
private val SIGNUPS = stringSetPreferencesKey("pending_onboarding_signup_emails")

private fun normalized(email: String) = email.trim().lowercase()

/** The only way to add a name: none that is blank gets into a set, so none is ever found in one. */
private suspend fun DataStore<Preferences>.change(name: String, block: (MutablePreferences) -> Unit) {
    if (name.isNotBlank()) edit { block(it) }
}

private fun Preferences.has(key: Preferences.Key<Set<String>>, name: String) = name in this[key].orEmpty()

private fun MutablePreferences.add(key: Preferences.Key<Set<String>>, name: String) {
    this[key] = this[key].orEmpty() + name
}

private fun MutablePreferences.drop(key: Preferences.Key<Set<String>>, name: String) {
    this[key] = (this[key] ?: return) - name
}
