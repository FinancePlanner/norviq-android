package org.norviq.core.data.security

/** Why [SecurityCodeManager] did not do what it was asked. The words for it are up to the screen. */
class SecurityCodeException(val kind: Kind) : Exception() {
    enum class Kind {
        /** Not six digits. */
        INVALID_CODE,

        /** No code is set. */
        NOT_CONFIGURED,

        /** The current code is another one. */
        VERIFICATION_FAILED,

        /** The phone has no random numbers to give. The code of before stays. */
        RANDOM_GENERATION_FAILED
    }
}
