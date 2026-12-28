package y1.advanced.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** Keep the editable drill and the seed used to play it. The generated loop belongs only to playback. */
@Serializable
internal data class DrillSnapshot(val drill: Drill, val seed: Long = 0) {
    // History stays compact in preferences and in memory. Only the open drill needs decoding.
    fun pack(): String {
        val bytes = ByteArrayOutputStream()
        DeflaterOutputStream(bytes).use { it.write(format.encodeToString(this).encodeToByteArray()) }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    companion object {
        private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        fun unpack(value: String): DrillSnapshot? = runCatching {
            val bytes = Base64.getDecoder().decode(value)
            InflaterInputStream(bytes.inputStream()).bufferedReader().use { format.decodeFromString<DrillSnapshot>(it.readText()) }
        }.getOrNull()
    }
}

/** Consecutive balls with identical settings share a single snapshot. */
@Serializable
data class PlayedVersion(val snapshot: String, val balls: Int, val ms: Long)

@Serializable
data class SessionSpan(val start: Long, val end: Long)
