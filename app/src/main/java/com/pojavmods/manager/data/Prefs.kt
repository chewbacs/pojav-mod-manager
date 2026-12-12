package com.pojavmods.manager.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var treeUri: Uri?
        get() = sp.getString("tree", null)?.let(Uri::parse)
        set(v) = sp.edit().putString("tree", v?.toString()).apply()

    var curseForgeKey: String
        get() = sp.getString("cf_key", "") ?: ""
        set(v) = sp.edit().putString("cf_key", v.trim()).apply()

    var source: Source
        get() = runCatching { Source.valueOf(sp.getString("source", "")!!) }.getOrDefault(Source.MODRINTH)
        set(v) = sp.edit().putString("source", v.name).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0)
        set(v) = sp.edit().putLong("last_update_check", v).apply()

    /** Version already announced by notification, so it is not repeated. */
    var notifiedVersion: String?
        get() = sp.getString("notified_version", null)
        set(v) = sp.edit().putString("notified_version", v).apply()

    /** «No mostrar más» on the single-player profile tip of server installations. */
    var singlePlayerTipHidden: Boolean
        get() = sp.getBoolean("sp_tip_hidden", false)
        set(v) = sp.edit().putBoolean("sp_tip_hidden", v).apply()

    /** Server installations (path keys) for which a single-player profile was already created. */
    var singlePlayerCreatedFor: Set<String>
        get() = sp.getStringSet("sp_created", emptySet()).orEmpty().toSet()
        set(v) = sp.edit().putStringSet("sp_created", v).apply()

    /** Dependencies found in game logs that mods don't declare: mod id → mod ids it needs. */
    fun learnedDeps(): Map<String, Set<String>> = LearnedDeps.parse(sp.getString("learned_deps", null))

    /** Remembers [pairs] (mod id, dependency id); returns the ones that were new. */
    fun learnDeps(pairs: List<Pair<String, String>>): List<Pair<String, String>> {
        val cur = learnedDeps()
        val fresh = pairs.filter { (m, d) -> d !in cur[m].orEmpty() }
        if (fresh.isNotEmpty()) sp.edit().putString("learned_deps", LearnedDeps.serialize(LearnedDeps.merge(cur, fresh))).apply()
        return fresh
    }

    /** mc version and loader chosen by hand for an installation, when its profile doesn't say. */
    fun override(path: List<String>): Pair<String?, Loader?> {
        val s = sp.getString("override:" + path.joinToString("/"), null) ?: return null to null
        val (mc, l) = s.split("|", limit = 2).let { it[0] to it.getOrNull(1) }
        return mc.ifBlank { null } to l?.let { runCatching { Loader.valueOf(it) }.getOrNull() }
    }

    fun setOverride(path: List<String>, mc: String?, loader: Loader?) =
        sp.edit().putString("override:" + path.joinToString("/"), "${mc ?: ""}|${loader?.name ?: ""}").apply()

    /** fileName → "SOURCE:projectId" for mods installed by this app, per game folder. */
    fun manifest(path: List<String>): Map<String, String> {
        val json = sp.getString(manifestKey(path), null) ?: return emptyMap()
        val o = JSONObject(json)
        return o.keys().asSequence().associateWith { o.getString(it) }
    }

    fun setManifest(path: List<String>, m: Map<String, String>) =
        sp.edit().putString(manifestKey(path), JSONObject(m as Map<*, *>).toString()).apply()

    fun recordInstall(path: List<String>, fileName: String, sourceKey: String) = edit(path) { it[fileName] = sourceKey }
    fun forget(path: List<String>, fileName: String) = edit(path) { it.remove(fileName) }

    private fun edit(path: List<String>, f: (MutableMap<String, String>) -> Unit) {
        val m = manifest(path).toMutableMap().also(f)
        sp.edit().putString(manifestKey(path), JSONObject(m as Map<*, *>).toString()).apply()
    }

    private fun manifestKey(path: List<String>) = "manifest:" + path.joinToString("/")
}
