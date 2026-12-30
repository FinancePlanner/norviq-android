package org.norviq.app.start

import javax.inject.Inject
import org.norviq.core.data.auth.SignOutUseCase

/**
 * For a feature that wants the user out. A screen that the app hosts itself asks `MainViewModel`, which also knows the
 * session that the button was shown in.
 */
internal class AppSignOut @Inject constructor(private val session: SessionAccess) : SignOutUseCase {
    override suspend fun invoke(source: SignOutUseCase.Source): Boolean =
        session.signOut(source = source).await() != SignOut.FAILED
}
