package com.quarta.app.data

import android.content.Context
import android.net.Uri
import com.quarta.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class CloudinaryUploadResult(
    val secureUrl: String,
    val resourceType: String,
    val bytes: Long,
    val format: String,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val mimeType: String
)

/**
 * Unsigned Cloudinary uploads for profile images and chat attachments.
 * The API secret must never be stored in this Android client.
 */
class CloudinaryImageUploader(private val context: Context) {
    companion object {
        const val MAX_IMAGE_BYTES = 100L * 1024L * 1024L
        const val MAX_VIDEO_BYTES = 500L * 1024L * 1024L
        const val MAX_AUDIO_BYTES = 150L * 1024L * 1024L
        const val MAX_FILE_BYTES = 100L * 1024L * 1024L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val CHUNKED_THRESHOLD_BYTES = 90L * 1024L * 1024L
        private const val UPLOAD_CHUNK_BYTES = 20 * 1024 * 1024
    }

    suspend fun upload(uri: Uri, resourceType: String = "image"): String {
        require(resourceType == "image" || resourceType == "video") {
            "Неподдерживаемый формат загрузки"
        }
        val maxBytes = if (resourceType == "video") MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
        return uploadInternal(uri, resourceType, "quarta/profiles", maxBytes, null).secureUrl
    }

    suspend fun uploadAttachment(uri: Uri, type: String, fileName: String): CloudinaryUploadResult {
        val resourceType = when (type) {
            "photo" -> "image"
            "video", "music" -> "video"
            "file" -> "raw"
            else -> error("Неподдерживаемый тип вложения")
        }
        val maxBytes = when (type) {
            "photo" -> MAX_IMAGE_BYTES
            "video" -> MAX_VIDEO_BYTES
            "music" -> MAX_AUDIO_BYTES
            else -> MAX_FILE_BYTES
        }
        return uploadInternal(uri, resourceType, "quarta/chats", maxBytes, fileName)
    }

    private suspend fun uploadInternal(
        uri: Uri,
        resourceType: String,
        folder: String,
        maxBytes: Long,
        providedFileName: String?
    ): CloudinaryUploadResult = withContext(Dispatchers.IO) {
        val cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
        val uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()
        require(cloudName.isNotBlank()) { "Cloudinary не настроен: укажи CLOUDINARY_CLOUD_NAME" }
        require(uploadPreset.isNotBlank()) { "Не задан unsigned upload preset Cloudinary" }

        val resolver = context.contentResolver
        val contentType = resolver.getType(uri) ?: when (resourceType) {
            "image" -> "image/jpeg"
            "video" -> "video/mp4"
            else -> "application/octet-stream"
        }
        if (resourceType == "image") require(contentType.startsWith("image/")) { "Выбери изображение" }
        if (resourceType == "video" && !contentType.startsWith("video/") && !contentType.startsWith("audio/")) {
            error("Выбери видео или аудиофайл")
        }

        val assetSize = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        val maxLabel = when (resourceType) {
            "image" -> "100 МБ"
            "video" -> if (contentType.startsWith("audio/")) "150 МБ" else "500 МБ"
            else -> "100 МБ"
        }
        require(assetSize < 0L || assetSize <= maxBytes) {
            "Размер файла превышает ограничение Quarta: $maxLabel"
        }

        val safeFileName = (providedFileName ?: "quarta-upload")
            .replace("\r", "")
            .replace("\n", "")
            .replace("\\", "_")
            .replace("\"", "'")
            .map { if (it.code in 32..126) it else '_' }
            .joinToString("")
            .take(160)
            .ifBlank { "quarta-upload" }

        val json = if (assetSize > CHUNKED_THRESHOLD_BYTES) {
            uploadChunked(
                uri, cloudName, uploadPreset, resourceType, folder,
                safeFileName, contentType, assetSize
            )
        } else {
            uploadSingle(
                uri, cloudName, uploadPreset, resourceType, folder,
                safeFileName, contentType, maxBytes, maxLabel
            )
        }

        val secureUrl = json.optString("secure_url")
        require(secureUrl.startsWith("https://")) {
            "Cloudinary не вернул безопасную ссылку на файл"
        }
        CloudinaryUploadResult(
            secureUrl = secureUrl,
            resourceType = json.optString("resource_type", resourceType),
            bytes = json.optLong("bytes", assetSize.coerceAtLeast(0L)),
            format = json.optString("format"),
            width = json.optInt("width", 0),
            height = json.optInt("height", 0),
            durationMs = (json.optDouble("duration", 0.0) * 1000.0).toLong(),
            mimeType = contentType
        )
    }

    private fun uploadSingle(
        uri: Uri,
        cloudName: String,
        uploadPreset: String,
        resourceType: String,
        folder: String,
        fileName: String,
        contentType: String,
        maxBytes: Long,
        maxLabel: String
    ): JSONObject {
        val boundary = "----QuartaUpload${UUID.randomUUID().toString().replace("-", "")}"
        val connection = URL(
            "https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload"
        ).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 20_000
        connection.readTimeout = 120_000
        connection.setChunkedStreamingMode(STREAM_BUFFER_BYTES)
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

        try {
            DataOutputStream(connection.outputStream).use { output ->
                writeTextField(output, boundary, "upload_preset", uploadPreset)
                writeTextField(output, boundary, "folder", folder)
                writeFileHeader(output, boundary, fileName, contentType)

                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Не удалось открыть выбранный файл")
                var totalBytes = 0L
                input.use { stream ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        totalBytes += count
                        require(totalBytes <= maxBytes) {
                            "Размер файла превышает ограничение Quarta: $maxLabel"
                        }
                        output.write(buffer, 0, count)
                    }
                }
                require(totalBytes > 0L) { "Выбран пустой файл" }
                writeClosingBoundary(output, boundary)
                output.flush()
            }
            return readUploadResponse(connection, uploadPreset)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Cloudinary requires its own Content-Range/X-Unique-Upload-Id protocol
     * for assets above 100 MB. HTTP transfer chunking alone is not sufficient.
     */
    private fun uploadChunked(
        uri: Uri,
        cloudName: String,
        uploadPreset: String,
        resourceType: String,
        folder: String,
        fileName: String,
        contentType: String,
        totalBytes: Long
    ): JSONObject {
        val uploadId = UUID.randomUUID().toString()
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Не удалось открыть выбранный файл")
        input.use { stream ->
            var start = 0L
            var finalResponse: JSONObject? = null
            val buffer = ByteArray(UPLOAD_CHUNK_BYTES)

            while (start < totalBytes) {
                val expected = minOf(buffer.size.toLong(), totalBytes - start).toInt()
                var count = 0
                while (count < expected) {
                    val read = stream.read(buffer, count, expected - count)
                    if (read < 0) break
                    if (read > 0) count += read
                }
                require(count == expected) { "Файл изменился или не удалось прочитать все данные" }

                val boundary = "----QuartaChunk${UUID.randomUUID().toString().replace("-", "")}"
                val prefix = buildString {
                    append("--$boundary\r\n")
                    append("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n")
                    append(uploadPreset).append("\r\n")
                    append("--$boundary\r\n")
                    append("Content-Disposition: form-data; name=\"folder\"\r\n\r\n")
                    append(folder).append("\r\n")
                    append("--$boundary\r\n")
                    append("Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n")
                    append("Content-Type: $contentType\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                val suffix = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
                val connection = URL(
                    "https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload"
                ).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 20_000
                connection.readTimeout = 120_000
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                connection.setRequestProperty("X-Unique-Upload-Id", uploadId)
                connection.setRequestProperty(
                    "Content-Range",
                    "bytes $start-${start + count - 1}/$totalBytes"
                )
                connection.setFixedLengthStreamingMode(prefix.size.toLong() + count + suffix.size)

                try {
                    DataOutputStream(connection.outputStream).use { output ->
                        output.write(prefix)
                        output.write(buffer, 0, count)
                        output.write(suffix)
                        output.flush()
                    }
                    val response = readUploadResponse(connection, uploadPreset)
                    start += count
                    if (start == totalBytes) finalResponse = response
                } finally {
                    connection.disconnect()
                }
            }
            return finalResponse ?: error("Cloudinary не завершил загрузку файла")
        }
    }

    private fun writeTextField(output: DataOutputStream, boundary: String, name: String, value: String) {
        output.writeBytes("--$boundary\r\n")
        output.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
        output.write(value.toByteArray(Charsets.UTF_8))
        output.writeBytes("\r\n")
    }

    private fun writeFileHeader(output: DataOutputStream, boundary: String, fileName: String, mimeType: String) {
        output.writeBytes("--$boundary\r\n")
        output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n")
        output.writeBytes("Content-Type: $mimeType\r\n\r\n")
    }

    private fun writeClosingBoundary(output: DataOutputStream, boundary: String) {
        output.writeBytes("\r\n--$boundary--\r\n")
    }

    private fun readUploadResponse(connection: HttpURLConnection, uploadPreset: String): JSONObject {
        val code = connection.responseCode
        val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val detail = runCatching {
                val json = JSONObject(response)
                json.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: json.optString("error").takeIf { it.isNotBlank() }
            }.getOrNull().orEmpty().take(240)
            when (code) {
                413 -> error("Cloudinary отклонил файл: превышен лимит размера сервиса. Уменьши файл. $detail")
                400 -> error("Cloudinary не принял файл (HTTP 400). Проверь unsigned preset «$uploadPreset» и разрешённые форматы/типы ресурсов. $detail")
                else -> error("Не удалось загрузить файл в Cloudinary (HTTP $code). $detail")
            }
        }
        return JSONObject(response)
    }
}
