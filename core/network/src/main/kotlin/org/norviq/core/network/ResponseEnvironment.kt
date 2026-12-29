package org.norviq.core.network

import okhttp3.Response
import org.norviq.core.common.AppEnvironment

/**
 * The environment the call was sent to, whatever has been chosen since. A session is saved with that of its sign-in.
 * Null for a call with an address of its own, and for a response that did not come from the API's call factory.
 */
fun Response.environment(): AppEnvironment? = request.tag(AppEnvironment::class.java)
