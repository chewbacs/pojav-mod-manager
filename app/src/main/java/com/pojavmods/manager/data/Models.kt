package com.pojavmods.manager.data

enum class Source(val label: String) { MODRINTH("Modrinth"), CURSEFORGE("CurseForge"), OWN("Mis mods") }

enum class Loader(val label: String, val modrinth: String, val curseForge: Int) {
    FABRIC("Fabric", "fabric", 4),
    FORGE("Forge", "forge", 1),
    NEOFORGE("NeoForge", "neoforge", 6),
    QUILT("Quilt", "quilt", 5);

    /** Loaders whose mods also run on this one (Quilt loads Fabric mods). */
    val compatible: List<Loader> get() = if (this == QUILT) listOf(QUILT, FABRIC) else listOf(this)
}

data class ModHit(
    val source: Source,
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val iconUrl: String?,
    val downloads: Long,
    val pageUrl: String,
) {
    val key: String get() = "${source.name}:$id"
}

data class ModFile(
    val source: Source,
    val projectId: String,
    val fileId: String,
    val fileName: String,
    val url: String?,
    val versionName: String,
    val date: String,
    val requiredProjectIds: List<String>,
)

/** A launcher profile (entry of launcher_profiles.json). */
data class ProfileInfo(
    val name: String,
    val versionId: String,
    val mcVersion: String?,
    val loader: Loader?,
    /** Its key in launcher_profiles.json. */
    val key: String = "",
) {
    val summary: String
        get() = listOfNotNull(loader?.label ?: "Vanilla", mcVersion).joinToString(" ")

    /** "Name · Fabric 1.20.1", or just the summary when the name already says it. */
    val label: String
        get() = if (name.equals(summary, true) || summary.startsWith(name, true)) summary else "$name · $summary"
}

/** A game folder (its own mods/), as path segments from the picked tree, and the profiles using it. */
data class Installation(
    val name: String,
    val path: List<String>,
    val profiles: List<ProfileInfo>,
    val modCount: Int,
    /** Plays on a server through AutoModpack (its jar or its folder is there). */
    val server: Boolean = false,
) {
    val key: String get() = path.joinToString("/")
    val mainProfile: ProfileInfo? get() = profiles.firstOrNull { it.loader != null } ?: profiles.firstOrNull()
}

data class InstalledMod(
    val fileName: String,
    val size: Long,
    val enabled: Boolean,
    val name: String,
    val version: String?,
    val iconUrl: String? = null,
    val source: Source? = null,
    val projectId: String? = null,
    val pageUrl: String? = null,
    val update: ModFile? = null,
    /** Metadata read from the jar; null until scanned. */
    val jar: JarInfo? = null,
    /** Projects (on [source]) that this file's catalog page says it requires. */
    val requires: List<String> = emptyList(),
    /** The offered update changes the major version: can break addons and worlds. */
    val majorUpdate: Boolean = false,
    /** AutoModpack, or a mod the server's pack brought: the app leaves it alone. */
    val fromServer: Boolean = false,
) {
    val key: String? get() = if (source != null && projectId != null) "${source.name}:$projectId" else null
}

class ManualDownloadException(val title: String, val pageUrl: String) :
    Exception("$title no permite descargas desde otras apps")

class NoCompatibleFileException(val title: String) :
    Exception("$title no tiene versión para esta combinación de Minecraft y loader")
