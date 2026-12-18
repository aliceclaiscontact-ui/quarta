package com.quarta.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Uploads profile images with Cloudinary's unsigned preset. The Cloud Name is
 * user-configured because it is public configuration; no API secret is stored.
 */
class CloudinaryImageUploader(private val context: Context) {
    private val prefs = context.getSharedPreferences("quarta_media_upload", Context.MODE_PRIVATE)

    fun getCloudName(): String = prefs.getString("cloud_name", "").orEmpty()

    fun setCloudName(value: String) {
        prefs.edit().putString("cloud_name", value).apply()
    }

    suspend fun upload(uri: Uri, resourceType: String = "image"): String = withContext(Dispatchers.IO) {
        require(resourceType == "image" || resourceType == "video") { "Неподдерживаемый формат загрузки" }
        val cloudName = getCloudName()
        require(cloudName.isNotBlank()) {
            "Сначала укажи Cloud Name в настройках профиля загрузки изображений"
        }
        val resolver = context.contentResolver
        val contentType = resolver.getType(uri) ?: "image/jpeg"
        require(if (resourceType == "video") contentType.startsWith("video/") else contentType.startsWith("image/")) {
            if (resourceType == "video") "Выбери видеофайл" else "Можно загружать только изображения"
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Не удалось открыть выбранный файл")
        val maxBytes = if (resourceType == "video") 30L * 1024L * 1024L else 12L * 1024L * 1024L
        require(bytes.isNotEmpty() && bytes.size.toLong() <= maxBytes) {
            if (resourceType == "video") "Видео должно занимать не более 30 МБ" else "Изображение пустое или превышает 12 МБ"
        }

        val boundary = "----QuartaUpload${UUID.randomUUID().toString().replace("-", "")}"
        val connection = (URL("https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload").openConnection() as HttpURLConnection)
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 20_000
        connection.readTimeout = 45_000
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

        try {
            DataOutputStream(connection.outputStream).use { output ->
                fun field(name: String, value: String) {
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    output.write(value.toByteArray(Charsets.UTF_8))
                    output.writeBytes("\r\n")
                }
                field("upload_preset", "quartamedia")
                field("folder", "quarta/profiles")
                output.writeBytes("--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"profile-image\"\r\n")
                output.writeBytes("Content-Type: $contentType\r\n\r\n")
                output.write(bytes)
                output.writeBytes("\r\n--$boundary--\r\n")
                output.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(response).optString("error").ifBlank { response } }.getOrDefault(response)
                error("Cloudinary не принял изображение ($code): $detail")
            }
            val secureUrl = JSONObject(response).optString("secure_url")
            require(secureUrl.startsWith("https://")) { "Сервис не вернул безопасную ссылку изображения" }
            secureUrl
        } finally {
            connection.disconnect()
        }
    }
}
