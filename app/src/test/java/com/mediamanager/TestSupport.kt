package com.mediamanager

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediamanager.automation.ScreenSnapshot
import com.mediamanager.automation.rules.RulesFile
import com.mediamanager.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

object TestSupport {
    private val json = Json { ignoreUnknownKeys = true }

    fun resource(path: String): String =
        requireNotNull(javaClass.classLoader!!.getResource(path)) { "missing test resource $path" }.readText()

    /** The built-in TikTok rules, read from the app's assets folder. */
    fun tiktokRules(): RulesFile {
        val f = listOf("src/main/assets/rules/tiktok.json", "app/src/main/assets/rules/tiktok.json").map(::File).first { it.exists() }
        return json.decodeFromString(RulesFile.serializer(), f.readText())
    }

    fun rules(text: String): RulesFile = json.decodeFromString(RulesFile.serializer(), text)

    /** A TikTok test dump, keeping only TikTok's windows (the real app reads only those). */
    fun screen(name: String): ScreenSnapshot {
        val root = Json.parseToJsonElement(resource("screens/tiktok/$name.json")).jsonObject
        val windows = root["windows"]!!.jsonArray.filter { w -> w.toString().contains("com.zhiliaoapp.musically:id/") }
        return ScreenSnapshot.fromJson(JsonObject(mapOf("windows" to JsonArray(windows))))
    }

    fun memoryDb(): AppDatabase {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        runBlocking { db.ensureSeeded() }
        return db
    }

    fun fixedClock(iso: String, zone: String = "Europe/Berlin"): Clock = Clock.fixed(Instant.parse(iso), ZoneId.of(zone))
}
