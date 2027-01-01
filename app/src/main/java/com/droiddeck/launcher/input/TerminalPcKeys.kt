package com.droiddeck.launcher.input

class TerminalPcKeys(private val write: (String) -> Unit) {
    private val held = HashSet<Int>()
    private var caps = false

    fun clear() {
        held.clear()
    }

    fun key(code: Int, down: Boolean) {
        if (code == KEY_CAPSLOCK) {
            if (down) caps = !caps
            return
        }
        if (code in PC_MODIFIERS) {
            if (down) held += code else held -= code
            return
        }
        if (!down) return

        val shift = KEY_LEFTSHIFT in held || KEY_RIGHTSHIFT in held
        val ctrl = 29 in held || 97 in held
        val alt = 56 in held || 100 in held

        val text = when (code) {
            1 -> "\u001B"
            14 -> "\u007F"
            15 -> if (shift) "\u001B[Z" else "\t"
            28 -> "\r"
            57 -> if (ctrl) "\u0000" else " "
            59 -> "\u001BOP"
            60 -> "\u001BOQ"
            61 -> "\u001BOR"
            62 -> "\u001BOS"
            63 -> "\u001B[15~"
            64 -> "\u001B[17~"
            65 -> "\u001B[18~"
            66 -> "\u001B[19~"
            67 -> "\u001B[20~"
            68 -> "\u001B[21~"
            87 -> "\u001B[23~"
            88 -> "\u001B[24~"
            102 -> "\u001B[H"
            104 -> "\u001B[5~"
            105 -> "\u001B[D"
            106 -> "\u001B[C"
            107 -> "\u001B[F"
            108 -> "\u001B[B"
            109 -> "\u001B[6~"
            110 -> "\u001B[2~"
            111 -> "\u001B[3~"
            103 -> "\u001B[A"
            else -> typed(PC_KEYS[code], shift, ctrl)
        } ?: return
        write(if (alt) "\u001B$text" else text)
    }

    private fun typed(key: PcKey?, shift: Boolean, ctrl: Boolean): String? {
        if (key == null || key.label.length != 1) return null
        val base = key.label[0]
        if (ctrl) {
            return when (base.lowercaseChar()) {
                in 'a'..'z' -> (base.lowercaseChar() - 'a' + 1).toChar().toString()
                '[' -> "\u001B"
                '\\' -> "\u001C"
                ']' -> "\u001D"
                '^' -> "\u001E"
                '_' -> "\u001F"
                '/' -> "\u007F"
                else -> null
            }
        }
        val ch = when {
            base.isLetter() -> if (shift xor caps) base.uppercaseChar() else base
            shift -> key.shifted?.firstOrNull() ?: base
            else -> base
        }
        return ch.toString()
    }

    private companion object {
        const val KEY_CAPSLOCK = 58
        const val KEY_LEFTSHIFT = 42
        const val KEY_RIGHTSHIFT = 54
    }
}
