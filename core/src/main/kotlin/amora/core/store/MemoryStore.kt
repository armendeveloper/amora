package amora.core.store

import amora.core.model.Memory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** What she remembers about the owner. Ids ("m1", "m2"...) are never reused. */
class MemoryStore(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {

    @Serializable
    private data class Saved(val nextId: Int = 1, val memories: List<Memory> = emptyList())

    private var saved: Saved = load()
    private val state = MutableStateFlow(saved.memories)
    val memories: StateFlow<List<Memory>> = state.asStateFlow()

    /** Saves [text], or returns the existing memory when the same fact is already saved. */
    @Synchronized
    fun add(text: String): Memory {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        saved.memories.firstOrNull { it.text.equals(clean, ignoreCase = true) }?.let { return it }
        val memory = Memory("m${saved.nextId}", clean, clock())
        persist(Saved(saved.nextId + 1, saved.memories + memory))
        return memory
    }

    @Synchronized
    fun remove(id: String): Boolean {
        if (saved.memories.none { it.id == id }) return false
        persist(saved.copy(memories = saved.memories.filterNot { it.id == id }))
        return true
    }

    @Synchronized
    fun clear() = persist(saved.copy(memories = emptyList()))

    private fun persist(next: Saved) {
        saved = next
        file.writeAtomically(AmoraJson.encodeToString(Saved.serializer(), next))
        state.value = next.memories
    }

    private fun load(): Saved =
        if (!file.exists()) Saved()
        else runCatching { AmoraJson.decodeFromString(Saved.serializer(), file.readText()) }.getOrElse { Saved() }
}
