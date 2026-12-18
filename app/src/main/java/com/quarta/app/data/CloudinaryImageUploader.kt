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

/**
 * Uploads media with a Cloudinary unsigned upload preset.
 *
 * Cloud name and upload preset are public client configuration. The API secret
 * is deliberately not included in the Android application: signed uploads must
 * be created by a trusted server.
 */
class CloudinaryImageUploader(private val context: Context) {
    companion object {
        const val MAX_IMAGE_BYTES = 100L * 1024L * 1024L
        const val MAX_VIDEO_BYTES = 500L * 1024L * 1024L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
    }

    suspend fun upload(uri: Uri, resourceType: String = "image"): String =
        withContext(Dispatchers.IO) {
            require(resourceType == "image" || resourceType == "video") {
                "Неподдерживаемый формат загрузки"
            }

            val cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
            val uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()
            require(cloudName.isNotBlank()) {
                "Cloudinary не настроен: добавь CLOUDINARY_CLOUD_NAME в настройки сборки"
            }
            require(uploadPreset.isNotBlank()) {
                "Не задан unsigned upload preset Cloudinary"
            }

            val maxBytes = if (resourceType == "video") MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
            val maxLabel = if (resourceType == "video") "500 МБ" else "100 МБ"
            val resolver = context.contentResolver
            val contentType = resolver.getType(uri)
                ?: if (resourceType == "video") "video/mp4" else "image/jpeg"
            require(
                if (resourceType == "video") contentType.startsWith("video/")
                else contentType.startsWith("image/")
            ) {
                if (resourceType == "video") "Выбери видеофайл" else "Можно загружать только изображения"
            }

            val assetSize = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            require(assetSize < 0L || assetSize <= maxBytes) {
                "Размер файла превышает ограничение Quarta: $maxLabel"
            }

            val boundary = "----QuartaUpload${UUID.randomUUID().toString().replace("-", "")}"
            val connection = URL(
                "https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload"
            ).openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 20_000
            connection.readTimeout = 90_000
            connection.setChunkedStreamingMode(STREAM_BUFFER_BYTES)
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

            try {
                DataOutputStream(connection.outputStream).use { output ->
                    fun field(name: String, value: String) {
                        output.writeBytes("--$boundary\r\n")
                        output.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                        output.write(value.toByteArray(Charsets.UTF_8))
                        output.writeBytes("\r\n")
                    }

                    field("upload_preset", uploadPreset)
                    field("folder", "quarta/profiles")
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"quarta-upload\"\r\n")
                    output.writeBytes("Content-Type: $contentType\r\n\r\n")

                    val input = resolver.openInputStream(uri)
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
                    output.writeBytes("\r\n--$boundary--\r\n")
                    output.flush()
                }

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
                        413 -> error("Cloudinary отклонил файл: превышен лимит размера сервиса (HTTP 413). Попробуй уменьшить файл. $detail")
                        400 -> error("Cloudinary не принял загрузку (HTTP 400). Проверь unsigned preset «$uploadPreset» и разрешённый тип ресурса. $detail")
                        else -> error("Не удалось загрузить файл в Cloudinary (HTTP $code). $detail")
                    }
                }

                val secureUrl = JSONObject(response).optString("secure_url")
                require(secureUrl.startsWith("https://")) {
                    "Сервис не вернул безопасную ссылку на файл"
                }
                secureUrl
            } finally {
                connection.disconnect()
            }
        }
}
