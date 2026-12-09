package com.mediamanager.automation

import com.mediamanager.data.db.VideoEntity

object CaptionBuilder {
    /** TikTok: caption, blank line, then tags as "#tag" separated by spaces. The title is not used on TikTok. */
    fun tiktok(caption: String, tags: List<String>): String {
        val tagLine = tags.map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(" ") { if (it.startsWith("#")) it else "#$it" }
        return listOf(caption.trim(), tagLine).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    fun tiktok(video: VideoEntity): String = tiktok(video.caption, video.tags)
}
