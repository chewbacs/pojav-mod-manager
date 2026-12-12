package com.pojavmods.manager.data

/** A library or mod that owns a Java package, so a missing class can be traced back to it. */
data class ClassOwner(val prefix: String, val modId: String, val name: String)

/** Finds the mod behind a mod id or a missing class, and where to download it. */
object DepLookup {
    /** Package prefixes (slash form) of common libraries and mods others build on. */
    val OWNERS = listOf(
        ClassOwner("mezz/jei/", "jei", "Just Enough Items (JEI)"),
        ClassOwner("software/bernie/geckolib", "geckolib", "GeckoLib"),
        ClassOwner("mod/azure/azurelib/", "azurelib", "AzureLib"),
        ClassOwner("dev/architectury/", "architectury", "Architectury API"),
        ClassOwner("top/theillusivec4/curios/", "curios", "Curios API"),
        ClassOwner("top/theillusivec4/caelus/", "caelus", "Caelus API"),
        ClassOwner("vazkii/patchouli/", "patchouli", "Patchouli"),
        ClassOwner("com/github/alexthe666/citadel/", "citadel", "Citadel"),
        ClassOwner("net/blay09/mods/balm/", "balm", "Balm"),
        ClassOwner("me/shedaniel/clothconfig", "cloth_config", "Cloth Config API"),
        ClassOwner("me/shedaniel/autoconfig", "cloth_config", "Cloth Config API"),
        ClassOwner("me/shedaniel/rei/", "roughlyenoughitems", "Roughly Enough Items (REI)"),
        ClassOwner("dev/emi/emi/", "emi", "EMI"),
        ClassOwner("dev/latvian/mods/kubejs/", "kubejs", "KubeJS"),
        ClassOwner("dev/latvian/mods/rhino/", "rhino", "Rhino"),
        ClassOwner("com/teamresourceful/resourcefullib/", "resourcefullib", "Resourceful Lib"),
        ClassOwner("fuzs/puzzleslib/", "puzzleslib", "Puzzles Lib"),
        ClassOwner("fuzs/forgeconfigapiport/", "forgeconfigapiport", "Forge Config API Port"),
        ClassOwner("com/simibubi/create/", "create", "Create"),
        ClassOwner("dev/kosmx/playerAnim/", "playeranimator", "playerAnimator"),
        ClassOwner("yesman/epicfight/", "epicfight", "Epic Fight"),
        ClassOwner("thedarkcolour/kotlinforforge/", "kotlinforforge", "Kotlin for Forge"),
        ClassOwner("snownee/kiwi/", "kiwi", "Kiwi"),
        ClassOwner("net/darkhax/bookshelf/", "bookshelf", "Bookshelf"),
        ClassOwner("com/teamabnormals/blueprint/", "blueprint", "Blueprint"),
        ClassOwner("mcjty/theoneprobe/", "theoneprobe", "The One Probe"),
        ClassOwner("terrablender/", "terrablender", "TerraBlender"),
        ClassOwner("com/obscuria/obscureapi/", "obscure_api", "Obscure API"),
        ClassOwner("com/blamejared/crafttweaker/", "crafttweaker", "CraftTweaker"),
        ClassOwner("net/mehvahdjukaar/moonlight/", "moonlight", "Moonlight Lib"),
        ClassOwner("com/natamus/collective/", "collective", "Collective"),
        ClassOwner("net/p3pp3rf1y/sophisticatedcore/", "sophisticatedcore", "Sophisticated Core"),
        ClassOwner("com/anthonyhilyard/iceberg/", "iceberg", "Iceberg"),
        ClassOwner("dev/shadowsoffire/placebo/", "placebo", "Placebo"),
        ClassOwner("dev/ftb/mods/ftblibrary/", "ftblibrary", "FTB Library"),
        ClassOwner("com/mrcrayfish/framework/", "framework", "Framework"),
        ClassOwner("com/jozufozu/flywheel/", "flywheel", "Flywheel"),
        ClassOwner("team/lodestar/lodestone/", "lodestone", "Lodestone"),
    ).sortedByDescending { it.prefix.length }

    /** Mod ids whose Modrinth slug is not the id itself (or a dash/underscore variant of it). */
    private val SLUGS = mapOf(
        "architectury" to "architectury-api",
        "cloth_config" to "cloth-config",
        "roughlyenoughitems" to "rei",
        "resourcefullib" to "resourceful-lib",
        "puzzleslib" to "puzzles-lib",
        "forgeconfigapiport" to "forge-config-api-port",
        "epicfight" to "epic-fight",
        "kotlinforforge" to "kotlin-for-forge",
        "bookshelf" to "bookshelf-lib",
        "theoneprobe" to "the-one-probe",
        "obscure_api" to "obscure-api",
        "sophisticatedcore" to "sophisticated-core",
    )

    /** Mod ids that never point at Modrinth's project of the same name (different mods). */
    private val NOT_ON_MODRINTH = setOf("lodestone", "framework", "ftblibrary")

    /** Classes of the game, the loader or Java: missing ones mean a wrong version, not a missing mod. */
    private val PLATFORM = listOf("java/", "javax/", "jdk/", "sun/", "net/minecraft/", "com/mojang/", "net/minecraftforge/", "net/neoforged/", "net/fabricmc/loader/", "org/spongepowered/")

    /** The mod that owns [className] ("mezz.jei.api.X" or "mezz/jei/api/X"), or null if unknown. */
    fun ownerOf(className: String): ClassOwner? {
        val c = className.replace('.', '/')
        return OWNERS.firstOrNull { c.startsWith(it.prefix) }
    }

    fun isPlatform(className: String): Boolean {
        val c = className.replace('.', '/')
        return PLATFORM.any { c.startsWith(it) }
    }

    fun norm(s: String) = s.lowercase().replace(Regex("""\(.*?\)|\[.*?]"""), "").replace(Regex("[^a-z0-9]"), "")

    /** Slugs to try for a mod id, best guess first. */
    fun slugsFor(id: String): List<String> =
        (listOfNotNull(SLUGS[id]) + listOf(id, id.replace('_', '-'), id.replace("_", ""))).distinct()

    /** Looks [id] (a mod id from a jar or a log) up on Modrinth, then CurseForge, for this instance. */
    fun find(id: String, mc: String?, loader: Loader?, curseForge: CurseForgeApi?): Fix.Install? {
        val slugs = slugsFor(id)
        if (id !in NOT_ON_MODRINTH) {
            for (s in slugs) {
                val (pid, title) = ModrinthApi.lookup(s) ?: continue
                if (ModrinthApi.bestFile(pid, mc, loader) != null) return Fix.Install(Source.MODRINTH, pid, title)
            }
            // Mod ids rarely match slugs exactly ("alexscaves" vs "alexs-caves"): search and compare loosely.
            val key = norm(id)
            val hit = runCatching { ModrinthApi.search(id.replace('_', ' '), mc, loader, 0, 10) }.getOrDefault(emptyList())
                .firstOrNull { norm(it.pageUrl.substringAfterLast('/')) == key || norm(it.title) == key }
            if (hit != null && ModrinthApi.bestFile(hit.id, mc, loader) != null) return Fix.Install(Source.MODRINTH, hit.id, hit.title)
        }
        val cf = curseForge ?: return null
        for (s in slugs) {
            val (pid, title) = runCatching { cf.bySlug(s) }.getOrNull() ?: continue
            if (cf.bestFile(pid, mc, loader) != null) return Fix.Install(Source.CURSEFORGE, pid, title)
        }
        return null
    }
}
