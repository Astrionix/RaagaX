package com.music.raaga.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.awt.event.KeyEvent as Awt

internal enum class DesktopKeyScope(val title: String) {
    ANYWHERE("Anywhere"),
    PLAYER("Expanded Player"),
    STAGE("Immersive Stage"),
}

internal data class DesktopChord(
    val keyCode: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val meta: Boolean = false,
) {
    val whileTyping: Boolean
        get() = ctrl || alt || meta || isFunctionKey(keyCode)

    val saved: String
        get() {
            val mods = buildString {
                if (ctrl) append('c')
                if (alt) append('a')
                if (shift) append('s')
                if (meta) append('m')
            }
            return if (mods.isEmpty()) keyCode.toString() else "$mods+$keyCode"
        }

    val caps: List<String>
        get() = buildList {
            if (ctrl) add("Ctrl")
            if (alt) add(if (DesktopPlatform.isMac) "Option" else "Alt")
            if (shift) add("Shift")
            if (meta) add(if (DesktopPlatform.isMac) "Cmd" else "Win")
            add(keyLabel(keyCode))
        }

    fun format(): String = caps.joinToString("+")

    companion object {
        fun of(event: KeyEvent): DesktopChord = DesktopChord(
            keyCode = event.key.nativeKeyCode,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            shift = event.isShiftPressed,
            meta = event.isMetaPressed,
        )

        fun parse(raw: String): DesktopChord? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val plus = trimmed.indexOf('+')
            if (plus < 0) {
                val code = trimmed.toIntOrNull() ?: return null
                return DesktopChord(keyCode = code)
            }
            val mods = trimmed.substring(0, plus)
            val code = trimmed.substring(plus + 1).toIntOrNull() ?: return null
            return DesktopChord(
                keyCode = code,
                ctrl = 'c' in mods,
                alt = 'a' in mods,
                shift = 's' in mods,
                meta = 'm' in mods,
            )
        }

        internal fun primary(keyCode: Int, shift: Boolean = false, alt: Boolean = false): DesktopChord =
            if (DesktopPlatform.isMac) {
                DesktopChord(keyCode = keyCode, meta = true, shift = shift, alt = alt)
            } else {
                DesktopChord(keyCode = keyCode, ctrl = true, shift = shift, alt = alt)
            }

        private fun isFunctionKey(code: Int): Boolean =
            code in Awt.VK_F1..Awt.VK_F12 || code == Awt.VK_ESCAPE

        internal fun keyLabel(code: Int): String = when (code) {
            Awt.VK_SPACE -> "Space"
            Awt.VK_LEFT -> "←"
            Awt.VK_RIGHT -> "→"
            Awt.VK_UP -> "↑"
            Awt.VK_DOWN -> "↓"
            Awt.VK_ENTER -> "Enter"
            Awt.VK_SLASH -> "/"
            Awt.VK_COMMA -> ","
            Awt.VK_PERIOD -> "."
            Awt.VK_MINUS -> "-"
            Awt.VK_EQUALS -> "="
            Awt.VK_BACK_SPACE -> "Backspace"
            else -> Awt.getKeyText(code).takeIf { it.isNotBlank() && !it.startsWith("Unknown") } ?: "#$code"
        }
    }
}

private fun plain(code: Int, shift: Boolean = false, alt: Boolean = false) =
    listOf(DesktopChord(code, shift = shift, alt = alt))

private fun primary(code: Int, shift: Boolean = false, alt: Boolean = false) =
    listOf(DesktopChord.primary(code, shift = shift, alt = alt))

internal enum class DesktopCommand(
    val scope: DesktopKeyScope,
    val label: String,
    val defaultKeys: List<DesktopChord>,
) {
    QUICK_SEARCH(DesktopKeyScope.ANYWHERE, "Quick Search & Command Palette", primary(Awt.VK_K)),
    FIND_IN_PAGE(DesktopKeyScope.ANYWHERE, "Focus Search Bar", primary(Awt.VK_F)),
    PLAY_PAUSE(DesktopKeyScope.ANYWHERE, "Play / Pause", listOf(DesktopChord(Awt.VK_SPACE), DesktopChord(Awt.VK_K))),
    NEXT_TRACK(DesktopKeyScope.ANYWHERE, "Next track", listOf(DesktopChord.primary(Awt.VK_RIGHT), DesktopChord(Awt.VK_N, shift = true))),
    PREV_TRACK(DesktopKeyScope.ANYWHERE, "Previous track", listOf(DesktopChord.primary(Awt.VK_LEFT), DesktopChord(Awt.VK_P, shift = true))),
    SEEK_FORWARD(DesktopKeyScope.ANYWHERE, "Seek forward 10s", plain(Awt.VK_L)),
    SEEK_BACK(DesktopKeyScope.ANYWHERE, "Seek backward 10s", plain(Awt.VK_J)),
    VOL_UP(DesktopKeyScope.ANYWHERE, "Volume up", primary(Awt.VK_UP)),
    VOL_DOWN(DesktopKeyScope.ANYWHERE, "Volume down", primary(Awt.VK_DOWN)),
    MUTE(DesktopKeyScope.ANYWHERE, "Mute / Unmute", plain(Awt.VK_M)),
    TOGGLE_SHUFFLE(DesktopKeyScope.ANYWHERE, "Toggle shuffle", plain(Awt.VK_S)),
    CYCLE_REPEAT(DesktopKeyScope.ANYWHERE, "Cycle repeat mode", plain(Awt.VK_R)),
    TOGGLE_LIKE(DesktopKeyScope.ANYWHERE, "Like current track", primary(Awt.VK_L)),
    TOGGLE_SIDEBAR(DesktopKeyScope.ANYWHERE, "Collapse / expand library", listOf(DesktopChord.primary(Awt.VK_S, alt = true))),
    TOGGLE_QUEUE(DesktopKeyScope.ANYWHERE, "Toggle Queue panel", plain(Awt.VK_Q)),
    TOGGLE_LYRICS(DesktopKeyScope.ANYWHERE, "Toggle Lyrics panel", plain(Awt.VK_Y, shift = true)),
    OPEN_HOME(DesktopKeyScope.ANYWHERE, "Go to Home", plain(Awt.VK_H, alt = true)),
    OPEN_SETTINGS(DesktopKeyScope.ANYWHERE, "Open Settings", primary(Awt.VK_COMMA)),
    OPEN_SHORTCUTS(DesktopKeyScope.ANYWHERE, "Keyboard shortcuts", primary(Awt.VK_SLASH)),
    NAV_BACK(DesktopKeyScope.ANYWHERE, "Go back", plain(Awt.VK_LEFT, alt = true)),

    EXPAND_PLAYER(DesktopKeyScope.PLAYER, "Open / close Expanded Player", plain(Awt.VK_E)),
    IMMERSIVE_STAGE(DesktopKeyScope.PLAYER, "Immersive Lyrics Stage", listOf(DesktopChord(Awt.VK_I), DesktopChord(Awt.VK_L, shift = true))),
    TOGGLE_FULLSCREEN(DesktopKeyScope.PLAYER, "Toggle full screen", plain(Awt.VK_F11)),

    STAGE_BEAMS(DesktopKeyScope.STAGE, "Toggle stage edge beams", plain(Awt.VK_B)),
    STAGE_CLOCK(DesktopKeyScope.STAGE, "Toggle stage clock", plain(Awt.VK_C)),
    STAGE_CALM(DesktopKeyScope.STAGE, "Toggle calm motion", plain(Awt.VK_T)),
}

internal interface DesktopKeyMapStore {
    fun read(): String
    fun write(raw: String)
}

internal class DesktopKeyMapRegistry(
    private val store: DesktopKeyMapStore,
) {
    private var overrides: Map<DesktopCommand, List<DesktopChord>> = read(store.read())
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun keys(command: DesktopCommand): List<DesktopChord> =
        overrides[command] ?: command.defaultKeys

    fun changed(command: DesktopCommand): Boolean = command in overrides

    fun hasAnyChanges(): Boolean = overrides.isNotEmpty()

    fun hint(command: DesktopCommand): String? =
        keys(command).firstOrNull()?.format()

    fun find(chord: DesktopChord, scopes: List<DesktopKeyScope>): DesktopCommand? =
        scopes.firstNotNullOfOrNull { scope ->
            DesktopCommand.entries.firstOrNull { it.scope == scope && chord in keys(it) }
        }

    /**
     * Binds [chord] to [command], removing [chord] from any conflicting sibling command
     * in the same scope. Returns the displaced command if there was a conflict.
     */
    fun assign(command: DesktopCommand, chord: DesktopChord, add: Boolean = false): DesktopCommand? {
        val displaced = DesktopCommand.entries.firstOrNull {
            it != command && it.scope == command.scope && chord in keys(it)
        }
        val next = overrides.toMutableMap()
        if (displaced != null) {
            next[displaced] = keys(displaced) - chord
        }
        next[command] = if (add) (keys(command) + chord).distinct() else listOf(chord)
        commit(next)
        return displaced
    }

    fun clear(command: DesktopCommand) {
        commit(overrides + (command to emptyList()))
    }

    fun reset(command: DesktopCommand) {
        val next = overrides.toMutableMap()
        DesktopCommand.entries.forEach { other ->
            if (other != command && other.scope == command.scope && other in next) {
                next[other] = next.getValue(other) - command.defaultKeys.toSet()
            }
        }
        next.remove(command)
        commit(next)
    }

    fun resetAll() {
        commit(emptyMap())
    }

    private fun commit(next: Map<DesktopCommand, List<DesktopChord>>) {
        val sanitized = next.filter { (command, chords) -> chords != command.defaultKeys }
        overrides = sanitized
        store.write(write(sanitized))
        _revision.value += 1
    }

    companion object {
        internal fun read(saved: String): Map<DesktopCommand, List<DesktopChord>> {
            if (saved.isBlank()) return emptyMap()
            return saved.split(';').mapNotNull { entry ->
                val name = entry.substringBefore(':').trim()
                val command = DesktopCommand.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                val rawChords = entry.substringAfter(':', "")
                val chords = if (rawChords.isBlank()) emptyList() else rawChords.split('|').mapNotNull(DesktopChord::parse)
                command to chords
            }.toMap()
        }

        internal fun write(map: Map<DesktopCommand, List<DesktopChord>>): String =
            map.entries
                .filter { (command, chords) -> chords != command.defaultKeys }
                .sortedBy { it.key.ordinal }
                .joinToString(";") { (command, chords) ->
                    command.name + ":" + chords.joinToString("|") { it.saved }
                }
    }
}

internal object DesktopKeyMap {
    private const val PREF_KEY = "desktop_key_map_v1"

    private val registry = DesktopKeyMapRegistry(
        object : DesktopKeyMapStore {
            private val prefs by lazy { DesktopPersistence() }
            override fun read(): String = prefs.string(PREF_KEY, "")
            override fun write(raw: String) = prefs.saveString(PREF_KEY, raw)
        },
    )

    val revision: StateFlow<Int> get() = registry.revision

    fun keys(command: DesktopCommand): List<DesktopChord> = registry.keys(command)
    fun changed(command: DesktopCommand): Boolean = registry.changed(command)
    fun hasAnyChanges(): Boolean = registry.hasAnyChanges()
    fun hint(command: DesktopCommand): String? = registry.hint(command)
    fun find(chord: DesktopChord, scopes: List<DesktopKeyScope>): DesktopCommand? = registry.find(chord, scopes)
    fun assign(command: DesktopCommand, chord: DesktopChord, add: Boolean = false): DesktopCommand? =
        registry.assign(command, chord, add)
    fun clear(command: DesktopCommand) = registry.clear(command)
    fun reset(command: DesktopCommand) = registry.reset(command)
    fun resetAll() = registry.resetAll()

    fun usable(event: KeyEvent): Boolean {
        val code = event.key.nativeKeyCode
        val winRejected = !DesktopPlatform.isMac && event.isMetaPressed
        return !winRejected && code !in setOf(
            Awt.VK_SHIFT,
            Awt.VK_CONTROL,
            Awt.VK_ALT,
            Awt.VK_ALT_GRAPH,
            Awt.VK_WINDOWS,
            Awt.VK_META,
            Awt.VK_CAPS_LOCK,
            Awt.VK_TAB,
            Awt.VK_ESCAPE,
            Awt.VK_UNDEFINED,
        )
    }
}

/** Tracks whether an editable text field currently owns keyboard focus so single-letter hotkeys yield. */
internal object DesktopTypingFocus {
    private var count by mutableIntStateOf(0)
    var modalInputOpen by mutableStateOf(false)

    val active: Boolean
        get() = count > 0 || modalInputOpen

    fun push() {
        count += 1
    }

    fun pop() {
        if (count > 0) count -= 1
    }
}

@Composable
internal fun Modifier.trackTypingFocus(): Modifier {
    var owned by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (owned) DesktopTypingFocus.pop()
        }
    }
    return this.onFocusChanged { state ->
        if (state.isFocused && !owned) {
            owned = true
            DesktopTypingFocus.push()
        } else if (!state.isFocused && owned) {
            owned = false
            DesktopTypingFocus.pop()
        }
    }
}
