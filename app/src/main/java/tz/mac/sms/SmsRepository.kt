package tz.mac.sms

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat

data class Conversation(
    val threadId: Long,
    val address: String,
    val name: String,
    val snippet: String,
    val date: Long,
    val unread: Int
)

data class Message(
    val id: Long,
    val body: String,
    val date: Long,
    val type: Int, // 1 = imepokelewa, 2 = imetumwa, 4 = inatumwa, 5 = imeshindikana
    val subId: Int = -1,
    val status: Int = Telephony.Sms.STATUS_NONE // ripoti ya kufika: -1 hakuna, 0 imefika, 32 inasubiri, 64 imeshindikana
) {
    val isIncoming get() = type == Telephony.Sms.MESSAGE_TYPE_INBOX
}

data class SearchResult(
    val threadId: Long,
    val address: String,
    val name: String,
    val body: String,
    val date: Long
)

enum class Filter { NORMAL, PRIVATE }

object SmsRepository {

    private val nameCache = HashMap<String, String>()

    /** Orodha ya mwisho iliyopakiwa: inaonyeshwa papo hapo app ikifunguliwa tena. */
    @Volatile var lastNormal: List<Conversation>? = null
    @Volatile var lastPrivate: List<Conversation>? = null

    /** Mazungumzo yote, ya karibuni kwanza. */
    fun getThreads(context: Context, filter: Filter): List<Conversation> {
        val list = try { fastThreads(context, filter) } catch (_: Exception) { null }
            ?: slowThreads(context, filter)
        if (filter == Filter.NORMAL) lastNormal = list else lastPrivate = list
        return list
    }

    /**
     * Njia ya haraka: inasoma mstari mmoja kwa kila mazungumzo (siyo kila ujumbe),
     * kisha inaunganisha namba na majina kwa mkupuo mmoja.
     */
    private fun fastThreads(context: Context, filter: Filter): List<Conversation>? {
        val cr = context.contentResolver
        // 1) namba za mazungumzo (canonical addresses)
        val addrById = HashMap<Long, String>()
        cr.query(Uri.parse("content://mms-sms/canonical-addresses"), arrayOf("_id", "address"),
            null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(1)?.let { addrById[c.getLong(0)] = it }
        } ?: return null

        // 2) ujumbe ambao haujasomwa, kwa kila mazungumzo
        val unread = HashMap<Long, Int>()
        cr.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms.THREAD_ID),
            "${Telephony.Sms.READ} = 0", null, null)?.use { c ->
            while (c.moveToNext()) { val t = c.getLong(0); unread[t] = (unread[t] ?: 0) + 1 }
        }

        val privateSet = Prefs.privateNumbers(context)
        val wantPrivate = filter == Filter.PRIVATE
        val migrated = PrivateStore.migrated(context)
        val names = contactMap(context)
        val hidden = hiddenSp(context).all
        val out = ArrayList<Conversation>()

        // 3) mazungumzo yenyewe
        cr.query(Uri.parse("content://mms-sms/conversations?simple=true"),
            arrayOf("_id", "date", "message_count", "recipient_ids", "snippet"),
            null, null, "date DESC")?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(2) == 0) continue
                val ids = c.getString(3)?.trim()?.split(" ")?.mapNotNull { it.toLongOrNull() } ?: continue
                val address = ids.mapNotNull { addrById[it] }.joinToString(", ")
                if (address.isEmpty()) continue
                val isPriv = privateSet.contains(Prefs.normalize(address))
                // Ujumbe wa Private uko kwenye PrivateStore; hapa kuna wa kawaida tu (baada ya kuhamisha)
                if (!migrated && isPriv != wantPrivate) continue
                if (migrated && wantPrivate) continue
                val tid = c.getLong(0)
                if (c.getLong(1) <= (hidden[tid.toString()] as? Long ?: -1L)) continue // yamefutwa; yatarudi ujumbe mpya ukiingia
                out.add(Conversation(tid, address, nameFrom(names, address), c.getString(4) ?: "",
                    c.getLong(1), unread[tid] ?: 0))
            }
        } ?: return null
        return out
    }

    /** Njia ya zamani (inatumika tu kama ya haraka haipatikani kwenye simu hii). */
    private fun slowThreads(context: Context, filter: Filter): List<Conversation> {
        val result = LinkedHashMap<Long, Conversation>()
        val unreadCount = HashMap<Long, Int>()
        val privateSet = Prefs.privateNumbers(context)
        val names = contactMap(context)
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
                Telephony.Sms.DATE, Telephony.Sms.READ, Telephony.Sms.TYPE),
            null, null, "${Telephony.Sms.DATE} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val tid = c.getLong(0)
                val address = c.getString(1) ?: continue
                if (!PrivateStore.migrated(context) &&
                    privateSet.contains(Prefs.normalize(address)) != (filter == Filter.PRIVATE)) continue
                if (c.getInt(4) == 0 && c.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX)
                    unreadCount[tid] = (unreadCount[tid] ?: 0) + 1
                if (!result.containsKey(tid)) {
                    result[tid] = Conversation(tid, address, nameFrom(names, address),
                        c.getString(2) ?: "", c.getLong(3), 0)
                }
            }
        }
        return result.values.map { it.copy(unread = unreadCount[it.threadId] ?: 0) }
    }

    // ---------- Majina ya Contacts kwa mkupuo mmoja ----------
    @Volatile private var contacts: Map<String, String>? = null

    /** Ramani ya namba (tarakimu 9 za mwisho) → jina. Inasomwa mara moja tu. */
    fun contactMap(context: Context): Map<String, String> {
        contacts?.let { return it }
        val map = HashMap<String, String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                    null, null, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val num = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        map.putIfAbsent(Prefs.normalize(num), name)
                    }
                }
            } catch (_: Exception) { }
        }
        contacts = map
        return map
    }

    private fun nameFrom(names: Map<String, String>, address: String): String {
        if (address.any { it.isLetter() }) return address // mf. "AirtelMoney"
        return names[Prefs.normalize(address)] ?: address
    }

    /** Ujumbe wote wa mazungumzo moja, wa zamani kwanza. */
    /** Ujumbe wa mwisho [limit] wa mazungumzo (wa zamani kwanza). */
    fun getMessages(context: Context, threadId: Long, limit: Int = Int.MAX_VALUE): List<Message> {
        val list = ArrayList<Message>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(
                Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.DATE,
                Telephony.Sms.TYPE, Telephony.Sms.SUBSCRIPTION_ID, Telephony.Sms.STATUS
            ),
            "${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()),
            "${Telephony.Sms.DATE} DESC" + if (limit != Int.MAX_VALUE) " LIMIT $limit" else ""
        )?.use { c ->
            while (c.moveToNext() && list.size < limit) {
                list.add(Message(c.getLong(0), c.getString(1) ?: "", c.getLong(2), c.getInt(3), c.getInt(4),
                    if (c.isNull(5)) Telephony.Sms.STATUS_NONE else c.getInt(5)))
            }
        }
        list.reverse()
        return list
    }

    /** Hutafuta maneno au namba kwenye ujumbe wote. Ujumbe wa Private hauonyeshwi. */
    fun search(context: Context, query: String, limit: Int = 300): List<SearchResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val out = ArrayList<SearchResult>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.BODY} LIKE ? ESCAPE '\\' OR ${Telephony.Sms.ADDRESS} LIKE ? ESCAPE '\\'",
            arrayOf(like, like),
            "${Telephony.Sms.DATE} DESC"
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val address = c.getString(1) ?: continue
                if (!PrivateStore.migrated(context) && Prefs.isPrivate(context, address)) continue
                out.add(SearchResult(c.getLong(0), address, contactName(context, address),
                    c.getString(2) ?: "", c.getLong(3)))
            }
        }
        // Tafuta pia kwa jina la mtu kwenye Contacts
        if (out.isEmpty() || out.size < limit) {
            val byName = getThreads(context, Filter.NORMAL).filter {
                it.name.contains(q, ignoreCase = true) && out.none { r -> r.threadId == it.threadId }
            }.map { SearchResult(it.threadId, it.address, it.name, it.snippet, it.date) }
            out.addAll(0, byName)
        }
        return out
    }

    /** Hufuta ujumbe wote wa namba fulani (inatumika ukisahau nenosiri la Private). */
    fun deleteByAddress(context: Context, address: String) {
        val tid = threadIdFor(context, address)
        if (tid >= 0) deleteThread(context, tid)
    }

    // ---------- Ujumbe unaojirudia ----------
    private fun sameText(a: String) = a.trim().replace(Regex("\\s+"), " ").lowercase()

    /** Je, mtu huyu ametuma ujumbe huu huu ndani ya muda [windowMs] uliopita? */
    fun isDuplicate(context: Context, address: String, body: String, windowMs: Long): Boolean {
        if (windowMs <= 0 || body.isBlank()) return false
        val who = Prefs.normalize(address)
        val text = sameText(body)
        val since = System.currentTimeMillis() - windowMs
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
            "${Telephony.Sms.DATE} > ? AND LENGTH(${Telephony.Sms.BODY}) BETWEEN ? AND ?",
            arrayOf(since.toString(), (body.trim().length - 5).coerceAtLeast(0).toString(), (body.length + 5).toString()),
            "${Telephony.Sms.DATE} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val a = c.getString(0) ?: continue
                if (Prefs.normalize(a) == who && sameText(c.getString(1) ?: "") == text) return true
            }
        }
        return false
    }

    /** Nakala zilizopo tayari: ujumbe uliojirudia kutoka kwa mtu yuleyule ndani ya muda [windowMs]. */
    fun findDuplicates(context: Context, windowMs: Long): List<Long> {
        val lastSeen = HashMap<String, Long>()
        val dups = ArrayList<Long>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            null, null, "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val key = Prefs.normalize(c.getString(1) ?: continue) + "\u0000" + sameText(c.getString(2) ?: "")
                val date = c.getLong(3)
                val prev = lastSeen[key]
                if (prev != null && date - prev <= windowMs) dups.add(c.getLong(0))
                lastSeen[key] = date
            }
        }
        return dups
    }

    fun deleteMessages(context: Context, ids: List<Long>): Int {
        if (!isDefaultSmsApp(context)) return 0
        val cr = context.contentResolver
        var n = 0
        ids.chunked(400).forEach { chunk ->
            val got = try { cr.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms._ID} IN (${chunk.joinToString(",")})", null) } catch (_: Exception) { 0 }
            n += got
            // Mkupuo ukikataliwa, jaribu mmoja mmoja
            if (got < chunk.size) chunk.forEach { id ->
                try { n += cr.delete(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null) } catch (_: Exception) { }
            }
        }
        return n
    }

    private fun idsIn(context: Context, uri: Uri, where: String, args: Array<String>): List<Long> = try {
        val l = ArrayList<Long>()
        context.contentResolver.query(uri, arrayOf("_id"), where, args, null)?.use { while (it.moveToNext()) l.add(it.getLong(0)) }
        l
    } catch (_: Exception) { emptyList() }

    fun markRead(context: Context, threadId: Long) {
        if (!isDefaultSmsApp(context)) return
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        try {
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI, values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString())
            )
        } catch (_: Exception) { }
    }

    /**
     * Hufuta mazungumzo yote: kwanza kwa njia ya kawaida, kisha ujumbe mmoja mmoja (SMS na MMS) kama kuna uliobaki.
     * Simu ikikataa kabisa (mfano ujumbe wa laini iliyoondolewa), mazungumzo hufichwa hadi ujumbe mpya uingie.
     */
    fun deleteThread(context: Context, threadId: Long): Boolean {
        if (!isDefaultSmsApp(context) || threadId < 0) return false
        val cr = context.contentResolver
        try { cr.delete(Uri.withAppendedPath(Telephony.Threads.CONTENT_URI, threadId.toString()), null, null) } catch (_: Exception) { }
        val a = arrayOf(threadId.toString())
        deleteMessages(context, idsIn(context, Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID} = ?", a))
        idsIn(context, Telephony.Mms.CONTENT_URI, "${Telephony.Mms.THREAD_ID} = ?", a).forEach {
            try { cr.delete(Uri.withAppendedPath(Telephony.Mms.CONTENT_URI, it.toString()), null, null) } catch (_: Exception) { }
        }
        try { cr.delete(Uri.parse("content://mms-sms/conversations/obsolete"), null, null) } catch (_: Exception) { }
        val left = threadDate(context, threadId) ?: return true
        hide(context, threadId, left)
        return idsIn(context, Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID} = ?", a).isEmpty()
    }

    /** Tarehe ya mazungumzo kama bado yapo kwenye orodha ya simu; null = yamefutika kabisa. */
    private fun threadDate(context: Context, threadId: Long): Long? = try {
        context.contentResolver.query(Uri.parse("content://mms-sms/conversations?simple=true"),
            arrayOf("date", "message_count"), "_id = ?", arrayOf(threadId.toString()), null)
            ?.use { if (it.moveToFirst() && it.getInt(1) > 0) it.getLong(0) else null }
    } catch (_: Exception) { null }

    private fun hiddenSp(context: Context) = context.getSharedPreferences("hidden_threads", Context.MODE_PRIVATE)
    private fun hide(context: Context, threadId: Long, date: Long) = hiddenSp(context).edit().putLong(threadId.toString(), date).apply()

    fun threadIdFor(context: Context, address: String): Long =
        try { Telephony.Threads.getOrCreateThreadId(context, address) } catch (_: Exception) { -1L }

    /** Kama Mac - SMS ndiyo app ya SMS ya msingi. Android 10+ hutumia RoleManager. */
    fun isDefaultSmsApp(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            try {
                val rm = context.getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_SMS)) {
                    return rm.isRoleHeld(android.app.role.RoleManager.ROLE_SMS)
                }
            } catch (_: Exception) { }
        }
        return Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
    }

    /** Jina kutoka kwenye Contacts, au namba yenyewe kama halipo. */
    fun contactName(context: Context, address: String): String {
        nameCache[address]?.let { return it }
        if (address.any { it.isLetter() }) return address
        contactMap(context)[Prefs.normalize(address)]?.let { nameCache[address] = it; return it }
        var name = address
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)
                )
                context.contentResolver.query(
                    uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
                )?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: address }
            } catch (_: Exception) { }
        }
        nameCache[address] = name
        return name
    }

    fun clearNameCache() { nameCache.clear(); contacts = null }
}
