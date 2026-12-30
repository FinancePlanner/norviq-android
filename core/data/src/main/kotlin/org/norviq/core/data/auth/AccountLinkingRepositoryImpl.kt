package org.norviq.core.data.auth

import javax.inject.Inject
import org.norviq.core.data.auth.oauth.OAuthCoordinator
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthLinkedAccount
import org.norviq.core.model.auth.OAuthProvider

internal class AccountLinkingRepositoryImpl @Inject constructor(
    private val api: AccountLinkingApi,
    private val coordinator: OAuthCoordinator
) : AccountLinkingRepository {
    override suspend fun linkedAccounts(): List<OAuthLinkedAccount> = api.identities().accounts

    override suspend fun connect(provider: OAuthProvider): OAuthLinkResponse = coordinator.link(provider)
}
