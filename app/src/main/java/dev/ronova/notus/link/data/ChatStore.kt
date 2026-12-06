package dev.ronova.notus.link.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Chats live only on the phone: one JSON file per chat (so a damaged file loses one chat, not all of them)
 * plus a small index for the list. Works without any server.
 */
class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val lock = Any()
    private var index: MutableList<ChatMeta>? = null

    private fun file(id: String) = File(dir, "chat_$id.json")

    private fun atomicWrite(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun metaOf(c: Chat): ChatMeta {
        val last = c.messages.lastOrNull { it.content.isNotBlank() }?.content.orEmpty()
        return ChatMeta(c.id, c.title, c.updated, c.messages.size, last.replace('\n', ' ').take(120))
    }

    private fun loadIndex(): MutableList<ChatMeta> {
        index?.let { return it }
        val fromDisk: MutableList<ChatMeta>? = try {
            if (indexFile.exists()) {
                val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
                (0 until arr.length()).map { ChatMeta.fromJson(arr.getJSONObject(it)) }.toMutableList()
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
        val result: MutableList<ChatMeta>
        if (fromDisk != null) {
            result = fromDisk
        } else {                                              // no / broken index: rebuild it from the chat files
            val rebuilt = mutableListOf<ChatMeta>()
            val files = dir.listFiles { f -> f.name.startsWith("chat_") && f.name.endsWith(".json") }
            if (files != null) {
                for (f in files) {
                    try {
                        rebuilt.add(metaOf(Chat.fromJson(JSONObject(f.readText(Charsets.UTF_8)))))
                    } catch (e: Exception) {
                        // skip a damaged file
                    }
                }
            }
            writeIndex(rebuilt)
            result = rebuilt
        }
        index = result
        return result
    }

    private fun writeIndex(list: List<ChatMeta>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        try {
            atomicWrite(indexFile, arr.toString())
        } catch (e: Exception) {
            // the index is rebuilt from the chat files next time
        }
    }

    fun list(): List<ChatMeta> = synchronized(lock) { loadIndex().sortedByDescending { it.updated } }

    fun load(id: String): Chat? = synchronized(lock) {
        try {
            Chat.fromJson(JSONObject(file(id).readText(Charsets.UTF_8)))
        } catch (e: Exception) {
            null
        }
    }

    fun save(chat: Chat) = synchronized(lock) {
        try {
            atomicWrite(file(chat.id), chat.toJson().toString())
        } catch (e: Exception) {
            return@synchronized
        }
        val idx = loadIndex()
        val meta = metaOf(chat)
        val i = idx.indexOfFirst { it.id == chat.id }
        if (i >= 0) idx[i] = meta else idx.add(meta)
        writeIndex(idx)
    }

    fun delete(id: String) = synchronized(lock) {
        file(id).delete()
        val idx = loadIndex()
        idx.removeAll { it.id == id }
        writeIndex(idx)
    }

    fun deleteAll() = synchronized(lock) {
        dir.listFiles()?.forEach { it.delete() }
        index = mutableListOf()
    }

    /** Full-text search over the saved chats (titles and message texts). */
    fun search(query: String): List<ChatMeta> = synchronized(lock) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@synchronized loadIndex().sortedByDescending { it.updated }
        loadIndex().filter { m ->
            m.title.lowercase().contains(q) || (load(m.id)?.messages?.any { it.content.lowercase().contains(q) } ?: false)
        }.sortedByDescending { it.updated }
    }
}
