// JsonNames: the other spellings that the iOS client reads.
@file:OptIn(ExperimentalSerializationApi::class)

package org.norviq.core.model.auth

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import org.norviq.core.model.serializers.LenientInstantSerializer
import org.norviq.core.model.serializers.LenientListSerializer
import org.norviq.core.model.serializers.UppercaseUuidSerializer

/** [wire] is the name in a path and in analytics. */
@Serializable
enum class OAuthProvider(val wire: String, val displayName: String) {
    @SerialName("apple")
    APPLE("apple", "Apple"),

    @SerialName("google")
    GOOGLE("google", "Google"),

    @SerialName("x")
    X("x", "X")
}

@Serializable
data class OAuthStartRequest(
    @JsonNames("redirectUri") val redirectURI: String,
    /** The build that the bridge page sends the user back to. */
    val appClient: String? = null
)

@Serializable
data class OAuthStartResponse(
    @Serializable(UppercaseUuidSerializer::class)
    val flowId: UUID,
    @JsonNames("authorizationUrl") val authorizationURL: String,
    val expiresIn: Int
) {
    // The query of the address has the state in it.
    override fun toString(): String = "OAuthStartResponse(flowId=$flowId, authorizationURL=***, expiresIn=$expiresIn)"
}

@Serializable
data class OAuthExchangeRequest(
    @Serializable(UppercaseUuidSerializer::class)
    val flowId: UUID,
    val code: String,
    val state: String,
    val redirectURI: String
) {
    override fun toString(): String =
        "OAuthExchangeRequest(flowId=$flowId, code=***, state=***, redirectURI=$redirectURI)"
}

@Serializable
data class OAuthLinkedAccount(
    val provider: OAuthProvider,
    val connected: Boolean,
    val email: String? = null,
    val emailVerified: Boolean = false,
    @Serializable(LenientInstantSerializer::class)
    val connectedAt: Instant? = null
) {
    override fun toString(): String = "OAuthLinkedAccount(provider=$provider, connected=$connected, email=***, " +
        "emailVerified=$emailVerified, connectedAt=$connectedAt)"
}

@Serializable
data class OAuthLinkedAccountsResponse(
    /** Without any row that cannot be read, such as one of a provider that this build does not know. */
    @Serializable(LenientListSerializer::class)
    val accounts: List<OAuthLinkedAccount> = emptyList()
)

@Serializable
data class OAuthLinkResponse(
    val provider: OAuthProvider,
    val connected: Boolean,
    val email: String? = null,
    val message: String
) {
    override fun toString(): String =
        "OAuthLinkResponse(provider=$provider, connected=$connected, email=***, message=$message)"
}
