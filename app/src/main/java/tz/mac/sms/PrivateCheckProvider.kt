package tz.mac.sms

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import java.security.MessageDigest

/**
 * Dirisha la siri kwa ajili ya Mac-Call PEKE YAKE: "Je, namba hizi ziko Private?"
 * - Inajibu tu namba ulizouliza (haitoi orodha ya namba za Private).
 * - Inajibu app yenye jina tz.mac.call tu, na ufunguo wake wa kusaini unakumbukwa
 *   mara ya kwanza; app nyingine ikijifanya Mac-Call baadaye, inakataliwa.
 *
 * Matumizi: query(content://tz.mac.sms.privatecheck/check, selectionArgs = [namba1, namba2, ...])
 * → mistari yenye safu "n" kwa namba zilizo Private.
 */
class PrivateCheckProvider : ContentProvider() {

    companion object {
        private const val MAC_CALL = "tz.mac.call"
        private const val KEY_PIN = "mac_call_cert_pin"
    }

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val ctx = context ?: return null
        if (!allowed(ctx)) return null
        // Mteja wa Mac-POS: jina na deni. "fresh" huuliza seva deni la sasa hivi (namba moja).
        val kind = uri.lastPathSegment
        // Mac-Call inauliza: simu hii inatuma kumbukumbu Mac Ofisi? (ikiwa ndiyo, haihifadhi rekodi)
        if (kind == "office") return MatrixCursor(arrayOf("office")).apply { if (OfficeLog.on(ctx)) addRow(arrayOf<Any>(1)) }
        if (kind == "caller" || kind == "fresh") {
            val res = MatrixCursor(arrayOf("n", "name", "debt", "since", "at"))
            if (!Callers.on(ctx)) return res
            selectionArgs?.forEach { n ->
                if (n.isNotBlank() && !Prefs.isPrivate(ctx, n)) {
                    val v = (if (kind == "fresh") Callers.fresh(ctx, n) else null) ?: Callers.find(ctx, n)
                    if (v != null) res.addRow(arrayOf<Any>(n, v.name, v.debt, v.since, Callers.lastAt(ctx)))
                }
            }
            return res
        }
        val out = MatrixCursor(arrayOf("n"))
        selectionArgs?.forEach { n -> if (n.isNotBlank() && Prefs.isPrivate(ctx, n)) out.addRow(arrayOf(n)) }
        return out
    }

    private fun allowed(ctx: Context): Boolean {
        if (callingPackage != MAC_CALL) return false
        val cert = certHash(ctx, MAC_CALL) ?: return false
        val sp = ctx.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE)
        val pinned = sp.getString(KEY_PIN, null)
        if (pinned == null) { sp.edit().putString(KEY_PIN, cert).apply(); return true }
        return pinned == cert
    }

    @Suppress("DEPRECATION")
    private fun certHash(ctx: Context, pkg: String): String? = try {
        val pm = ctx.packageManager
        val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
        sig?.toByteArray()?.let { b ->
            MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) { null }

    override fun getType(uri: Uri): String? = null
    /**
     * Mac-Call inaripoti simu ya namba ya Private uliyoikata: inawekwa kama kumbukumbu
     * kwenye mazungumzo ya Private ya namba hiyo (haitumwi kama SMS kwa mtu huyo).
     * content://tz.mac.sms.privatecheck/declined  (uliyoikata)
     * content://tz.mac.sms.privatecheck/missed    (uliyoikosa)   values: n = namba, date = muda
     */
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val ctx = context ?: return null
        val kind = uri.lastPathSegment
        if ((kind != "declined" && kind != "missed") || !allowed(ctx)) return null
        val n = values?.getAsString("n")?.takeIf { it.isNotBlank() } ?: return null
        if (!Prefs.isPrivate(ctx, n)) return null
        val date = values.getAsLong("date") ?: System.currentTimeMillis()
        val l = Lang.localized(ctx)
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(date))
        val note = if (kind == "missed") R.string.missed_call_note else R.string.declined_call_note
        PrivateStore.insert(ctx, n, l.getString(note, time), date,
            android.provider.Telephony.Sms.MESSAGE_TYPE_INBOX, read = false)
        return uri
    }
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
