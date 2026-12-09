package com.mediamanager.automation

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Plain copy of one element. [ref] lets the device find the live element again. */
class ElementNode(
    val ref: Int,
    val text: String?,
    val desc: String?,
    val hint: String?,
    val viewId: String?,
    val className: String?,
    val clickable: Boolean,
    val editable: Boolean,
) {
    var parent: ElementNode? = null
        private set
    val children = mutableListOf<ElementNode>()

    fun add(child: ElementNode) {
        child.parent = this
        children += child
    }

    fun toJson(): JsonObject = buildJsonObject {
        text?.let { put("text", JsonPrimitive(it)) }
        desc?.let { put("desc", JsonPrimitive(it)) }
        hint?.let { put("hint", JsonPrimitive(it)) }
        viewId?.let { put("id", JsonPrimitive(it)) }
        className?.let { put("cls", JsonPrimitive(it)) }
        if (clickable) put("clickable", JsonPrimitive(true))
        if (editable) put("editable", JsonPrimitive(true))
        if (children.isNotEmpty()) put("children", JsonArray(children.map { it.toJson() }))
    }
}

/** All windows of the platform app at one moment, in tree order. */
class ScreenSnapshot(val roots: List<ElementNode>) {
    val all: List<ElementNode> by lazy {
        val out = mutableListOf<ElementNode>()
        fun walk(n: ElementNode) {
            out += n
            n.children.forEach(::walk)
        }
        roots.forEach(::walk)
        out
    }

    fun toJson(): String = JsonArray(roots.map { it.toJson() }).toString()

    companion object {
        /**
         * Reads a dump in the TikTok test's format ({"windows":[{"root":{...}}]}) or this class's own format
         * (a JSON array of roots). Refs are assigned in tree order.
         */
        fun fromJson(json: kotlinx.serialization.json.JsonElement): ScreenSnapshot {
            var next = 0
            fun node(o: JsonObject): ElementNode {
                fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
                val n = ElementNode(
                    ref = next++,
                    text = s("text"), desc = s("desc"), hint = s("hint"), viewId = s("id"), className = s("cls"),
                    clickable = o["clickable"]?.jsonPrimitive?.booleanOrNull ?: false,
                    editable = o["editable"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
                o["children"]?.jsonArray?.forEach { n.add(node(it.jsonObject)) }
                return n
            }
            val roots = if (json is JsonArray) {
                json.map { node(it.jsonObject) }
            } else {
                json.jsonObject["windows"]!!.jsonArray.mapNotNull { w -> w.jsonObject["root"]?.jsonObject?.let(::node) }
            }
            return ScreenSnapshot(roots)
        }
    }
}
