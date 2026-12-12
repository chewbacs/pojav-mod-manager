package com.pojavmods.manager.data

/**
 * Version comparison and range checks for mod metadata. Every check answers null when it cannot
 * tell, so the repair tool never flags a mod on a guess.
 */
object Versions {
    private val CORE = Regex("""^\s*[vV]?(\d+(?:\.\d+)*)(?=$|[-+ _])""")

    fun parts(v: String): List<Long>? =
        CORE.find(v)?.groupValues?.get(1)?.split('.')?.map { it.toLongOrNull() ?: return null }

    /**
     * The leading number of a mod's own version, ignoring the Minecraft version some authors put in it:
     * "1.20.1-0.5.1.j" → 0, "mc1.20.1-6.0.8" → 6, "2.5.1+mc1.20.1" → 2.
     */
    fun modMajor(v: String?, mc: String?): Long? {
        if (v.isNullOrBlank()) return null
        var x = v
        if (!mc.isNullOrBlank()) x = x.replace("mc$mc", " ").replace(mc, " ")
        x = x.replace(Regex("""(?i)\b(mc|forge|fabric|neoforge|quilt)\b"""), " ")
        return Regex("""\d+""").find(x)?.value?.toLongOrNull()
    }

    /** The mod's own version number in a version name ("Create 6.0.8 for mc1.20.1" → "6.0.8", "0.5.1.j" → "0.5.1"). */
    fun modVersion(v: String?, mc: String?): String? {
        if (v.isNullOrBlank()) return null
        var x = v
        if (!mc.isNullOrBlank()) x = x.replace("mc$mc", " ").replace(mc, " ")
        x = x.replace(Regex("""(?i)\b(mc|forge|fabric|neoforge|quilt)\b"""), " ")
        return Regex("""\d+(?:\.\d+)*""").find(x)?.value
    }

    /** Compares two mods' versions by their own numbers (see [modVersion]); null when either has none. */
    fun compareMod(a: String?, b: String?, mc: String?): Int? {
        val x = modVersion(a, mc) ?: return null
        val y = modVersion(b, mc) ?: return null
        return compare(x, y)
    }

    /** True when going from [from] to [to] changes the mod's major version (e.g. Create 0.5 → 6.0). */
    fun isMajorJump(from: String?, to: String?, mc: String?): Boolean {
        val a = modMajor(from, mc) ?: return false
        val b = modMajor(to, mc) ?: return false
        return a != b
    }

    fun compare(a: String, b: String): Int? {
        val x = parts(a) ?: return null
        val y = parts(b) ?: return null
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    /** Forge/NeoForge maven range, e.g. "[1.20.1,1.21)" or "[47,)". A bare version is only a recommendation. */
    fun inMavenRange(v: String, spec: String?): Boolean? {
        val s = spec?.trim().orEmpty()
        if (s.isEmpty() || s == "*" || !(s.startsWith("[") || s.startsWith("("))) return true
        val ranges = Regex("""[\[(][^\])]*[\])]""").findAll(s).map { it.value }.toList()
        if (ranges.isEmpty()) return null
        var unknown = false
        for (r in ranges) {
            val inner = r.substring(1, r.length - 1)
            val ok: Boolean? = if (',' !in inner) {
                compare(v, inner.trim())?.let { it == 0 }
            } else {
                val (lo, hi) = inner.split(',', limit = 2).map { it.trim() }
                val loOk = if (lo.isEmpty()) true else compare(v, lo)?.let { if (r[0] == '[') it >= 0 else it > 0 }
                val hiOk = if (hi.isEmpty()) true else compare(v, hi)?.let { if (r.last() == ']') it <= 0 else it < 0 }
                if (loOk == null || hiOk == null) null else loOk && hiOk
            }
            if (ok == true) return true
            if (ok == null) unknown = true
        }
        return if (unknown) null else false
    }

    /** Fabric/Quilt version predicate: "*", ">=1.20 <1.21", "~1.20.1", "^1.2", "1.20.x"; alternatives joined by "||". */
    fun inFabricRange(v: String, spec: String?): Boolean? {
        val s = spec?.trim().orEmpty()
        if (s.isEmpty()) return true
        var unknown = false
        for (alt in s.split("||")) {
            val tokens = alt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            var all: Boolean? = true
            for (t in tokens) {
                val r = token(v, t)
                all = when {
                    r == false || all == false -> false
                    r == null || all == null -> null
                    else -> true
                }
            }
            if (all == true) return true
            if (all == null) unknown = true
        }
        return if (unknown) null else false
    }

    private fun token(v: String, t: String): Boolean? {
        if (t == "*") return true
        val op = Regex("""^(>=|<=|>|<|=|~|\^)?(.*)$""").find(t)!!
        val o = op.groupValues[1]
        val ver = op.groupValues[2]
        if (ver.endsWith(".x") || ver.endsWith(".*") || ver.endsWith(".X")) {
            val prefix = parts(ver.dropLast(2)) ?: return null
            val have = parts(v) ?: return null
            return have.size >= prefix.size && have.subList(0, prefix.size) == prefix
        }
        val c = compare(v, ver) ?: return null
        val p = parts(ver) ?: return null
        return when (o) {
            ">=" -> c >= 0
            "<=" -> c <= 0
            ">" -> c > 0
            "<" -> c < 0
            "~" -> c >= 0 && (parts(v)!!.getOrElse(0) { 0 } == p.getOrElse(0) { 0 }) &&
                (p.size < 2 || parts(v)!!.getOrElse(1) { 0 } == p[1])
            "^" -> c >= 0 && parts(v)!!.getOrElse(0) { 0 } == p.getOrElse(0) { 0 }
            else -> c == 0
        }
    }
}
