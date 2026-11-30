package amora.core.store

import amora.core.model.ChatMessage
import amora.core.model.Role
import amora.core.model.Settings
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoresTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun msg(id: String, role: Role = Role.USER) = ChatMessage(id, role, "text $id", at = 1L)

    @Test
    fun chatStore_roundTrips() {
        val file = tmp.root.resolve("chat.jsonl")
        val store = ChatStore(file)
        val msgs = listOf(msg("a"), msg("b", Role.HER), msg("c"))
        msgs.forEach(store::append)
        assertEquals(msgs, ChatStore(file).load())
    }

    @Test
    fun chatStore_skipsCorruptLines() {
        val file = tmp.root.resolve("chat.jsonl")
        val store = ChatStore(file)
        store.append(msg("a"))
        store.append(msg("b"))
        file.appendText("{\"id\":\"x\",\"ro")
        assertEquals(listOf("a", "b"), ChatStore(file).load().map { it.id })
    }

    @Test
    fun chatStore_appendAfterCorruptTailStillLoads() {
        val file = tmp.root.resolve("chat.jsonl")
        file.writeText("{\"id\":\"x\",\"ro")
        ChatStore(file).append(msg("a"))
        assertEquals(listOf("a"), ChatStore(file).load().map { it.id })
    }

    @Test
    fun chatStore_clearEmpties() {
        val file = tmp.root.resolve("chat.jsonl")
        val store = ChatStore(file)
        store.append(msg("a"))
        store.clear()
        assertEquals(emptyList(), store.load())
    }

    @Test
    fun memoryStore_addsWithIncrementingIds() {
        val file = tmp.root.resolve("memories.json")
        val store = MemoryStore(file) { 5L }
        assertEquals("m1", store.add("Likes tea").id)
        assertEquals("m2", store.add("Has a cat named Nuni").id)
        assertTrue(store.remove("m1"))
        assertFalse(store.remove("m1"))
        assertEquals("m3", store.add("Works as a teacher").id)
        val reloaded = MemoryStore(file) { 5L }
        assertEquals(listOf("m2", "m3"), reloaded.memories.value.map { it.id })
        assertEquals("m4", reloaded.add("Birthday is in May").id)
    }

    @Test
    fun memoryStore_dedupesIgnoringCaseAndSpace() {
        val store = MemoryStore(tmp.root.resolve("memories.json")) { 5L }
        val first = store.add("Likes tea")
        val second = store.add("  likes TEA ")
        assertEquals(first.id, second.id)
        assertEquals(1, store.memories.value.size)
    }

    @Test
    fun memoryStore_clearRemovesAll() {
        val store = MemoryStore(tmp.root.resolve("memories.json")) { 5L }
        store.add("Likes tea")
        store.clear()
        assertEquals(emptyList(), store.memories.value)
    }

    @Test
    fun settingsStore_defaultsWhenMissingOrCorrupt() {
        assertEquals(Settings(), SettingsStore(tmp.root.resolve("missing.json")).settings.value)
        val corrupt = tmp.root.resolve("corrupt.json").apply { writeText("{not json") }
        assertEquals(Settings(), SettingsStore(corrupt).settings.value)
    }

    @Test
    fun settingsStore_updatePersists() {
        val file = tmp.root.resolve("settings.json")
        SettingsStore(file).update { it.copy(herName = "Ani", userName = "Armen") }
        val reloaded = SettingsStore(file).settings.value
        assertEquals("Ani", reloaded.herName)
        assertEquals("Armen", reloaded.userName)
        assertEquals("hy-AM", reloaded.voiceLanguage)
    }
}
