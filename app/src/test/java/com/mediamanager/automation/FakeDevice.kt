package com.mediamanager.automation

import kotlinx.coroutines.test.TestScope

/**
 * Plays back recorded screens. [onTap] decides which screen comes next after a tap.
 * Text set on a field is remembered per element ref and returned by readText.
 */
class FakeDevice(
    private val scope: TestScope,
    var current: ScreenSnapshot?,
    private val packages: String = "com.zhiliaoapp.musically",
    var ignoreSetText: Boolean = false,
    var pasteResult: ((String) -> String)? = null,
    val onTap: FakeDevice.(ElementNode) -> Unit = {},
    /** Called before each snapshot, e.g. to let "uploading" turn into "posted" after a while. */
    val onSnapshot: FakeDevice.() -> Unit = {},
) : DeviceActions {
    val taps = mutableListOf<ElementNode>()
    val events = mutableListOf<String>()
    private val texts = mutableMapOf<Int, String>()
    var foreground: String? = packages
    var backPresses = 0

    /** Like the real service: taps find the element by ref in the latest snapshot, so a ref from an older one can hit another element. */
    private var latest: ScreenSnapshot? = null

    override suspend fun snapshot(packages: List<String>): ScreenSnapshot? {
        onSnapshot()
        latest = current
        return current
    }
    /** True = the screen never stops changing, like a playing video in TikTok's feed. */
    var alwaysChanging = false
    override fun lastEventAtMs(): Long = if (alwaysChanging) nowMs() else -1_000_000
    override fun nowMs(): Long = scope.testScheduler.currentTime
    override suspend fun tap(node: ElementNode): Boolean {
        val live = latest?.all?.getOrNull(node.ref) ?: return false
        taps += live
        events += "tap:" + (live.text ?: live.desc ?: firstText(live) ?: live.viewId)
        if (!live.clickable) return false
        onTap(live)
        return true
    }
    override suspend fun setText(node: ElementNode, text: String): Boolean {
        if (!ignoreSetText) texts[node.ref] = text
        return true
    }
    override suspend fun paste(node: ElementNode, text: String): Boolean {
        texts[node.ref] = pasteResult?.invoke(text) ?: text
        return true
    }
    override suspend fun readText(node: ElementNode): String? = texts[node.ref] ?: node.text
    override suspend fun back() {
        backPresses++
        events += "back"
    }
    override fun activePackage(): String? = foreground

    fun firstText(n: ElementNode): String? = n.text ?: n.children.firstNotNullOfOrNull { firstText(it) }
}
