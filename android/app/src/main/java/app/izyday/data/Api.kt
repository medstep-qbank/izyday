package app.izyday.data

import app.izyday.BuildConfig
import app.izyday.core.Lesson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Serializable data class GroupDto(val id: String, val name: String)
@Serializable data class CourseDto(val course: Int, val groups: List<GroupDto>)
@Serializable data class FacultyDto(val id: String, val name: String, val short: String, val courses: List<CourseDto>)
@Serializable data class ServerBuilding(val name: String, val address: String? = null)

@Serializable
data class Meta(
    val faculties: List<FacultyDto>,
    val buildings: List<ServerBuilding> = emptyList(),
    val contactTelegram: String = "",
    val minVersion: Int = 1,
    val latestVersion: Int = 1,
    val apkUrl: String = "",
    val announcement: String = "",
    val serverTime: Long = 0,
)

@Serializable
data class WeekDto(
    val groupId: String,
    val week: String,
    val monday: String,
    val lessons: List<Lesson>,
    val message: String? = null,
    val contentHash: String,
    val fetchedAt: Long,
)

class ApiException(val status: Int, message: String) : IOException(message)

/** Клиент сервера izyday. Обычный HttpURLConnection — отдельная HTTP-библиотека тут не нужна. */
object Api {
    private val base = BuildConfig.API_BASE

    private suspend fun get(path: String, etag: String? = null): Pair<Int, String?> = withContext(Dispatchers.IO) {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (etag != null) c.setRequestProperty("If-None-Match", etag)
            val code = c.responseCode
            if (code == 304) return@withContext 304 to null
            val body = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }
            if (code >= 400) throw ApiException(code, errorMessage(body) ?: "Ошибка сервера ($code)")
            code to body
        } finally {
            c.disconnect()
        }
    }

    private fun errorMessage(body: String?): String? = runCatching {
        json.decodeFromString<Map<String, String?>>(body!!)["message"]
    }.getOrNull()

    suspend fun meta(): Meta = json.decodeFromString(get("/v1/meta").second!!)

    /** Анонимная отметка «приложение живо» — только случайный номер установки. */
    suspend fun ping(installId: String): Unit = withContext(Dispatchers.IO) {
        val c = URL("$base/v1/ping").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write("""{"id":"$installId","platform":"android"}""".toByteArray()) }
            if (c.responseCode >= 400) throw ApiException(c.responseCode, "ping")
        } finally {
            c.disconnect()
        }
    }

    /** null — не изменилось (304). */
    suspend fun week(groupId: String, week: String, etag: String?): WeekDto? {
        val (code, body) = get("/v1/schedule?group=${URLEncoder.encode(groupId, "UTF-8")}&week=$week", etag?.let { "\"$it\"" })
        return if (code == 304) null else json.decodeFromString(body!!)
    }
}
