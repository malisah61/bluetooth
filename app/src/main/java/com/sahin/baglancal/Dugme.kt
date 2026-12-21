package com.sahin.baglancal

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Spotify komutları dinlemezse açık listedeki Çal düğmesine basar. Yalnızca Spotify penceresinde çalışır. */
class DugmeServisi : AccessibilityService() {
    companion object {
        @Volatile var ben: DugmeServisi? = null
        private val cal = Regex("(^|\\s)(çal|oynat|play)(\\s|$)", RegexOption.IGNORE_CASE)
        private val degil = Regex("duraklat|pause|sonraki|next|önceki|previous|indir|download|sıra|queue", RegexOption.IGNORE_CASE)
    }

    override fun onServiceConnected() { ben = this }
    override fun onDestroy() { ben = null; super.onDestroy() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Basılan düğmenin adını döndürür; bulunamazsa null. */
    fun calaBas(): String? {
        val kok = rootInActiveWindow?.takeIf { it.packageName == Calar.SPOTIFY } ?: return null
        val ekran = Rect().also { kok.getBoundsInScreen(it) }
        val adaylar = mutableListOf<Triple<AccessibilityNodeInfo, Int, String>>()
        gez(kok, 0) { n ->
            val ad = (n.contentDescription ?: n.text)?.toString()?.trim().orEmpty()
            val kimlik = n.viewIdResourceName.orEmpty()
            val y = Rect().also { n.getBoundsInScreen(it) }
            // Alttaki küçük oynatıcı eski şarkıyı çalar, onu alma
            val altta = y.centerY() > ekran.top + ekran.height() * 0.8
            if (n.isVisibleToUser && !altta && ad.length < 90 && !degil.containsMatchIn(ad)) {
                val puan = (if (kimlik.contains("button_play")) 4 else 0) +
                    (if (cal.containsMatchIn(ad)) 2 else 0) +
                    (if (n.className?.endsWith("Button") == true) 1 else 0)
                if (puan >= 2) tikla(n)?.let { adaylar += Triple(it, puan, ad.ifEmpty { kimlik }) }
            }
        }
        val (dugme, _, ad) = adaylar.maxByOrNull { it.second } ?: return null
        return if (dugme.performAction(AccessibilityNodeInfo.ACTION_CLICK)) ad else null
    }

    private fun tikla(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var x: AccessibilityNodeInfo? = n
        repeat(3) {
            if (x?.isClickable == true) return x
            x = x?.parent
        }
        return null
    }

    private fun gez(n: AccessibilityNodeInfo, derin: Int, is_: (AccessibilityNodeInfo) -> Unit) {
        is_(n)
        if (derin < 60) for (i in 0 until n.childCount) n.getChild(i)?.let { gez(it, derin + 1, is_) }
    }
}
