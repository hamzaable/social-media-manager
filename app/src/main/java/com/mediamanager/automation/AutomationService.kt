package com.mediamanager.automation

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * Reads the platform apps' screens and performs taps for the screen engine. It never acts on its own:
 * only the engine calls it, during a posting run.
 */
class AutomationService : AccessibilityService(), DeviceActions {

    companion object {
        @Volatile
        var instance: AutomationService? = null
            private set
    }

    @Volatile
    private var lastEvent = SystemClock.uptimeMillis()

    /** Live elements of the latest snapshot, by ref. Only the engine's thread uses it. */
    private var live: Map<Int, AccessibilityNodeInfo> = emptyMap()

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        lastEvent = SystemClock.uptimeMillis()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun lastEventAtMs(): Long = lastEvent
    override fun nowMs(): Long = SystemClock.uptimeMillis()

    override suspend fun snapshot(packages: List<String>): ScreenSnapshot? {
        val roots = windows.mapNotNull { it.root }.filter { it.packageName?.toString() in packages }
        if (roots.isEmpty()) return null
        var next = 0
        val map = HashMap<Int, AccessibilityNodeInfo>()
        fun build(n: AccessibilityNodeInfo, depth: Int): ElementNode {
            val e = ElementNode(
                ref = next++,
                text = n.text?.toString()?.takeUnless { n.isShowingHintText },
                desc = n.contentDescription?.toString(),
                hint = n.hintText?.toString(),
                viewId = n.viewIdResourceName,
                className = n.className?.toString(),
                clickable = n.isClickable,
                editable = n.isEditable,
            )
            map[e.ref] = n
            if (depth < 80) for (i in 0 until n.childCount) n.getChild(i)?.let { e.add(build(it, depth + 1)) }
            return e
        }
        val snap = ScreenSnapshot(roots.map { build(it, 0) })
        live = map
        return snap
    }

    override suspend fun tap(node: ElementNode): Boolean =
        live[node.ref]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false

    override suspend fun setText(node: ElementNode, text: String): Boolean {
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return live[node.ref]?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) ?: false
    }

    override suspend fun paste(node: ElementNode, text: String): Boolean {
        val n = live[node.ref] ?: return false
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("caption", text))
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    override suspend fun readText(node: ElementNode): String? {
        val n = live[node.ref] ?: return null
        n.refresh()
        return if (n.isShowingHintText) "" else n.text?.toString()
    }

    override suspend fun back() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    suspend fun home() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    /** Turns the screen off and shows the lock screen, as if the power button was pressed. */
    fun lockScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    override fun activePackage(): String? = rootInActiveWindow?.packageName?.toString()

    /** WebP screenshot of the whole screen, or null if Android refuses (rate limit, secure window). */
    suspend fun screenshot(quality: Int): ByteArray? = suspendCancellableCoroutine { cont ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val bmp = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                result.hardwareBuffer.close()
                val bytes = bmp?.let { b ->
                    ByteArrayOutputStream().use { out ->
                        b.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
                        out.toByteArray()
                    }
                }
                if (cont.isActive) cont.resume(bytes)
            }

            override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(null)
            }
        })
    }
}
