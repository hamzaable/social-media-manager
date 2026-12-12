package com.mediamanager.automation.rules

import android.content.Context
import android.net.Uri
import com.mediamanager.data.db.Platform
import kotlinx.serialization.json.Json
import java.io.File

class RulesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<Platform, RulesFile>()

    private fun importedFile(p: Platform) = File(context.filesDir, "rules/${p.name.lowercase()}.json")

    @Synchronized
    fun load(p: Platform): RulesFile = cache.getOrPut(p) {
        val f = importedFile(p)
        val text = if (f.exists()) f.readText() else context.assets.open(p.rulesAsset).bufferedReader().use { it.readText() }
        parse(text)
    }

    fun parse(text: String): RulesFile = json.decodeFromString(RulesFile.serializer(), text)

    /**
     * Information only: posting never blocks on the app version. Screens are matched by what they show,
     * and an unknown screen stops the run before the Post tap, so an app update can't post wrongly.
     */
    fun isTested(p: Platform, installedVersion: String?): Boolean =
        installedVersion != null && installedVersion in load(p).supportedAppVersions

    /** Validates and saves an imported rules file. Returns the validation result; saves only if it has no errors. */
    @Synchronized
    fun import(p: Platform, uri: Uri): ValidationResult {
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        val rules = runCatching { parse(text) }.getOrElse { return ValidationResult(listOf("not a valid rules file: ${it.message}"), emptyList()) }
        if (rules.platform != p.name) return ValidationResult(listOf("rules are for ${rules.platform}, not ${p.name}"), emptyList())
        val result = RulesValidator.validate(rules)
        if (result.ok) {
            importedFile(p).apply { parentFile?.mkdirs() }.writeText(text)
            cache[p] = rules
        }
        return result
    }

    @Synchronized
    fun resetToBuiltIn(p: Platform) {
        importedFile(p).delete()
        cache.remove(p)
    }
}
