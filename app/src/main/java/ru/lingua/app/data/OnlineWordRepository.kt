package ru.lingua.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Загружает списки слов из папки на GitHub.
 *
 * Для всего действует один порядок:
 * 1. Скачиваем из интернета. Получилось — сохраняем копию на телефоне.
 * 2. Не получилось — берём копию, сохранённую в прошлый раз.
 * 3. Копии нет — берём встроенный файл. Встроенные списки всегда есть в каталоге.
 */
class OnlineWordRepository(private val context: Context) : WordRepository {

    private val cacheDir = File(context.filesDir, "lists")
    private val indexFile = File(context.filesDir, "lists_index.json")

    // ---------- Какие списки есть ----------

    override suspend fun loadLists(): LoadedLists = withContext(Dispatchers.IO) {
        val builtin = builtinLists()
        val online = try {
            fetchListsFromGitHub()
        } catch (e: IOException) {
            Log.w(TAG, "Не удалось получить списки", e)
            emptyList()
        } catch (e: JSONException) {
            Log.w(TAG, "GitHub вернул неверный каталог", e)
            emptyList()
        }
        currentCoroutineContext().ensureActive()
        if (online.isNotEmpty()) {
            saveCache(indexFile, listsToJson(online).toByteArray())
            return@withContext LoadedLists(mergeLists(online, builtin), WordSource.Online)
        }

        val cached = try {
            if (indexFile.exists()) listsFromJson(indexFile.readText()) else emptyList()
        } catch (e: IOException) {
            Log.w(TAG, "Не удалось прочитать сохранённый каталог", e)
            emptyList()
        } catch (e: JSONException) {
            Log.w(TAG, "Сохранённый каталог повреждён", e)
            emptyList()
        }
        val source = if (cached.isEmpty()) WordSource.Builtin else WordSource.Cache
        LoadedLists(mergeLists(cached, builtin), source)
    }

    private fun mergeLists(preferred: List<WordListInfo>, builtin: List<WordListInfo>) =
        (preferred + builtin).distinctBy { it.id }.sortedBy { it.id.lowercase() }

    private fun fetchListsFromGitHub(): List<WordListInfo> {
        val api = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/contents/$LISTS_FOLDER?ref=$GITHUB_BRANCH"
        val array = JSONArray(decodeText(downloadBytes(api, accept = "application/vnd.github+json")))
        val lists = mutableListOf<WordListInfo>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val name = item.getString("name")
            if (item.optString("type") == "file" && name.endsWith(".txt", ignoreCase = true)) {
                lists += WordListInfo(
                    id = name,
                    title = titleFromFileName(name),
                    url = item.getString("download_url"),
                )
            }
        }
        return lists
    }

    private fun builtinLists(): List<WordListInfo> =
        (context.assets.list(ASSETS_FOLDER) ?: emptyArray())
            .filter { it.endsWith(".txt", ignoreCase = true) }
            .sortedBy { it.lowercase() }
            .map { WordListInfo(id = it, title = titleFromFileName(it), url = null) }

    // ---------- Слова одного списка ----------

    override suspend fun loadWords(list: WordListInfo, useNetwork: Boolean): LoadedWords =
        withContext(Dispatchers.IO) {
            val cacheFile = File(cacheDir, list.id)

            if (useNetwork && list.url != null) {
                try {
                    val bytes = downloadBytes(list.url)
                    val loaded = readWords(bytes, WordSource.Online)
                    currentCoroutineContext().ensureActive()
                    saveCache(cacheFile, bytes)
                    return@withContext loaded
                } catch (e: IOException) {
                    Log.w(TAG, "Не удалось скачать ${list.id}", e)
                }
            }

            if (cacheFile.exists()) {
                try {
                    return@withContext readWords(cacheFile.readBytes(), WordSource.Cache)
                } catch (e: IOException) {
                    Log.w(TAG, "Не удалось прочитать сохранённый список ${list.id}", e)
                }
            }

            if (builtinLists().any { it.id == list.id }) {
                val bytes = context.assets.open("$ASSETS_FOLDER/${list.id}").use { it.readBytes() }
                return@withContext readWords(bytes, WordSource.Builtin)
            }

            throw IOException("Список «${list.title}» недоступен. Проверьте подключение и попробуйте снова.")
        }

    private fun readWords(bytes: ByteArray, source: WordSource): LoadedWords {
        val parsed = parseWordList(decodeText(bytes))
        if (parsed.words.size < 2) throw IOException("В файле слишком мало слов: ${parsed.words.size}")
        return LoadedWords(parsed.words, source, parsed.skippedLines, parsed.type)
    }

    /** Читатели видят целиком предыдущий или новый файл, в том числе при одновременных загрузках. */
    private fun saveCache(file: File, bytes: ByteArray) {
        try {
            val directory = file.parentFile ?: throw IOException("Не найден каталог кэша")
            Files.createDirectories(directory.toPath())
            val temporary = Files.createTempFile(directory.toPath(), "lingua-", ".tmp")
            try {
                Files.write(temporary, bytes)
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Не удалось сохранить ${file.name}", e)
        }
    }

    // ---------- Сеть ----------

    private fun downloadBytes(address: String, accept: String? = null): ByteArray {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "Lingua-Android")
        if (accept != null) connection.setRequestProperty("Accept", accept)
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("Сервер ответил кодом $code")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    // ---------- Сохранение перечня списков ----------

    private fun listsToJson(lists: List<WordListInfo>): String {
        val array = JSONArray()
        lists.forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url))
        }
        return array.toString()
    }

    private fun listsFromJson(json: String): List<WordListInfo> {
        val array = JSONArray(json)
        return (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            WordListInfo(
                id = item.getString("id"),
                title = item.getString("title"),
                url = item.optString("url").ifEmpty { null },
            )
        }
    }

    private companion object {
        const val TAG = "OnlineWordRepository"
        const val ASSETS_FOLDER = "lists"
    }
}
