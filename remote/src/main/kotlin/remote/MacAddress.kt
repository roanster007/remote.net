package remote

/** The hardware address of a device. Unlike its IP address, it stays the same. */
@JvmInline
value class MacAddress private constructor(private val text: String) {
    /** Written as `AA:BB:CC:DD:EE:FF`. */
    override fun toString(): String = text

    companion object {
        private val PAIRS = Regex("""[0-9A-F]{2}([:-]?[0-9A-F]{2}){5}""")

        /** Accepts either case, with colons, hyphens or nothing between the pairs. Returns null for anything else. */
        fun parse(text: String): MacAddress? {
            val upper = text.trim().uppercase()
            if (!PAIRS.matches(upper)) return null
            return MacAddress(upper.filter { it.isLetterOrDigit() }.chunked(2).joinToString(":"))
        }
    }
}
