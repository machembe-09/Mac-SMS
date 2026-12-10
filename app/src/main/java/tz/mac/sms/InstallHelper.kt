package tz.mac.sms

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import java.io.File

/**
 * "Sakinisha kwenye simu nyingine":
 * 1. Link ya kudumu ya kupakua app (ukiweka project kwenye GitHub — angalia SOMA-KWANZA.md)
 * 2. Kutuma faili la app (APK) moja kwa moja kwa WhatsApp, Bluetooth, Drive n.k.
 */
object InstallHelper {

    private fun link(a: Activity): String? =
        a.getString(R.string.download_url).takeIf { it.startsWith("http") && !it.contains("JINA-LAKO") }

    fun showDialog(a: Activity) {
        val url = link(a)
        val message = if (url != null)
            a.getString(R.string.install_body_link, url)
        else
            a.getString(R.string.install_body_nolink)

        val b = AlertDialog.Builder(a)
            .setTitle(R.string.install_title)
            .setMessage(message)
            .setNeutralButton(R.string.close, null)
            .setNegativeButton(R.string.share_apk) { _, _ -> shareApk(a) }
        if (url != null) {
            b.setPositiveButton(R.string.share_link) { _, _ -> shareLink(a, url) }
        }
        b.show()
    }

    private fun shareLink(a: Activity, url: String) {
        a.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Mac - SMS", url))
        val text = a.getString(R.string.share_link_text, url)
        a.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            a.getString(R.string.share_link)
        ))
    }

    /** Hunakili APK iliyosakinishwa na kuituma kama faili. */
    private fun shareApk(a: Activity) {
        try {
            val src = File(a.applicationInfo.sourceDir)
            val dir = File(a.cacheDir, "apk").apply { mkdirs() }
            val out = File(dir, "Mac-SMS.apk")
            src.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
            val uri = FileProvider.getUriForFile(a, a.packageName + ".files", out)
            val send = Intent(Intent.ACTION_SEND)
                .setType("application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            a.startActivity(Intent.createChooser(send, a.getString(R.string.share_apk)))
        } catch (e: Exception) {
            Toast.makeText(a, a.getString(R.string.share_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
