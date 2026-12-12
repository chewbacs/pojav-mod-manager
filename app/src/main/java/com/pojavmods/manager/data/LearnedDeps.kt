package com.pojavmods.manager.data

import org.json.JSONArray
import org.json.JSONObject

/** Dependencies discovered in game logs that mods don't declare (e.g. better_tech_weapons → jei). */
object LearnedDeps {
    private val MOD_ID = Regex("""^[a-z][a-z0-9_\-]{1,63}$""")

    /** (mod id, dependency id) pairs worth remembering from a log's findings. */
    fun fromFindings(findings: List<LogFinding>): List<Pair<String, String>> = findings.mapNotNull { f ->
        val who = f.requester ?: return@mapNotNull null
        val dep = f.missingModId ?: return@mapNotNull null
        if (!f.undeclared || !MOD_ID.matches(who) || who == dep) null else who to dep
    }.distinct()

    fun merge(cur: Map<String, Set<String>>, add: List<Pair<String, String>>): Map<String, Set<String>> {
        val out = cur.mapValues { it.value.toMutableSet() }.toMutableMap()
        for ((m, d) in add) out.getOrPut(m) { mutableSetOf() } += d
        return out
    }

    /** Joins two "dependency → who needs it" maps. */
    fun mergeWho(a: Map<String, List<String>>, b: Map<String, List<String>>): Map<String, List<String>> {
        val out = linkedMapOf<String, MutableList<String>>()
        for ((k, v) in a.entries + b.entries) out.getOrPut(k) { mutableListOf() }.let { l -> v.forEach { if (it !in l) l += it } }
        return out
    }

    fun serialize(m: Map<String, Set<String>>): String =
        JSONObject().apply { m.forEach { (k, v) -> put(k, JSONArray(v.sorted())) } }.toString()

    fun parse(s: String?): Map<String, Set<String>> {
        if (s.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = JSONObject(s)
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) }.toSet() } }
        }.getOrDefault(emptyMap())
    }
}
