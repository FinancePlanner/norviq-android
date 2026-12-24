package org.norviq.core.network

import java.io.IOException
import java.lang.reflect.Type
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.decodeBareOrEnvelope
import retrofit2.Converter
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** JSON bodies; a response may be the value itself or `{"data": value}`. */
internal class EnvelopeConverterFactory(private val json: Json) : Converter.Factory() {
    private val plain = json.asConverterFactory("application/json".toMediaType())

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<out Annotation>,
        methodAnnotations: Array<out Annotation>,
        retrofit: Retrofit
    ): Converter<*, RequestBody>? = plain.requestBodyConverter(type, parameterAnnotations, methodAnnotations, retrofit)

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit
    ): Converter<ResponseBody, *> {
        val serializer = json.serializersModule.serializer(type)
        return Converter<ResponseBody, Any> { body -> decode(serializer, body) }
    }

    // This runs after the interceptors, so they cannot map its failures.
    private fun <T> decode(serializer: KSerializer<T>, body: ResponseBody): T {
        val text =
            try {
                body.string()
            } catch (e: IOException) {
                throw networkFailure(e)
            }
        return try {
            json.decodeBareOrEnvelope(serializer, text)
        } catch (_: IllegalArgumentException) {
            // Its message quotes the body, and the body can be a sign-in reply with tokens in it.
            throw ApiException(ApiError.Decoding("Unreadable reply, expected ${serializer.descriptor.serialName}"))
        }
    }
}
