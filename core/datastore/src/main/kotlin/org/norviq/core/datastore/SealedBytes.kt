package org.norviq.core.datastore

import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream

/** The file as it is: sealed bytes, or none when nobody is signed in. The store opens them itself. */
internal object SealedBytes : Serializer<ByteArray> {
    override val defaultValue = ByteArray(0)

    override suspend fun readFrom(input: InputStream): ByteArray = input.readBytes()

    override suspend fun writeTo(t: ByteArray, output: OutputStream) = output.write(t)
}
