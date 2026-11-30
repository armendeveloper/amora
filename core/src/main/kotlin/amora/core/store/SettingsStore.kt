package amora.core.store

import amora.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class SettingsStore(private val file: File) {

    private val state = MutableStateFlow(load())
    val settings: StateFlow<Settings> = state.asStateFlow()

    @Synchronized
    fun update(transform: (Settings) -> Settings) {
        val next = transform(state.value)
        file.writeAtomically(AmoraJson.encodeToString(Settings.serializer(), next))
        state.value = next
    }

    private fun load(): Settings =
        if (!file.exists()) Settings()
        else runCatching { AmoraJson.decodeFromString(Settings.serializer(), file.readText()) }.getOrElse { Settings() }
}
