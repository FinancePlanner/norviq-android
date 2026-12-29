package org.norviq.core.network

import okhttp3.Request
import retrofit2.Invocation

/** Marks a Retrofit method that offers the server the `mfa-auth-v1` capability. */
@Target(AnnotationTarget.FUNCTION)
annotation class MfaCapable

/** Marks a Retrofit method that sends no Authorization header and never refreshes the session. */
@Target(AnnotationTarget.FUNCTION)
annotation class NoAuth

/**
 * Marks a Retrofit method whose own answer can be a 401, such as a rejected code. A 401 that is still
 * there after a successful refresh then goes to the caller and does not end the session.
 */
@Target(AnnotationTarget.FUNCTION)
annotation class UnauthorizedIsAnswer

/** Whether the Retrofit method behind this request carries the marker [A]. */
internal inline fun <reified A : Annotation> Request.isMarked(): Boolean =
    tag(Invocation::class.java)?.method()?.isAnnotationPresent(A::class.java) == true
