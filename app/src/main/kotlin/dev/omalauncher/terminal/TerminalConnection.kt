package dev.omalauncher.terminal

interface TerminalConnection {
    val vt: Vt
    var onOutput: () -> Unit
    var onEvent: (VtEvent) -> Unit
    fun send(bytes: ByteArray): Boolean
    fun type(text: String): Boolean = send(text.encodeToByteArray())
    fun press(key: VtKey, mods: Int = 0, text: String? = null, unshifted: Int = 0): Boolean =
        vt.key(key, mods, text, unshifted)?.let(::send) ?: false
    fun paste(text: String): Boolean = vt.paste(text)?.let(::send) ?: false
    fun focus(gained: Boolean): Boolean = vt.focus(gained)?.let(::send) ?: false
    fun resize(cols: Int, rows: Int, cellWidth: Int = 0, cellHeight: Int = 0)
}
