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

    /** Mazungumzo yote, ya karibuni kwanza. */
    fun getThreads(context: Context, filter: Filter): List<Conversation> {
        val result = LinkedHashMap<Long, Conversation>()
        val unreadCount = HashMap<Long, Int>()
        val projection = arrayOf(
            Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
            Telephony.Sms.DATE, Telephony.Sms.READ, Telephony.Sms.TYPE
        )
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, projection, null, null,
            "${Telephony.Sms.DATE} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val tid = c.getLong(0)
                val address = c.getString(1) ?: continue
                if (Prefs.isPrivate(context, address) != (filter == Filter.PRIVATE)) continue
                val isUnread = c.getInt(4) == 0 && c.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX
                if (isUnread) unreadCount[tid] = (unreadCount[tid] ?: 0) + 1
                if (!result.containsKey(tid)) {
                    result[tid] = Conversation(
                        threadId = tid,
                        address = address,
                        name = contactName(context, address),
                        snippet = c.getString(2) ?: "",
                        date = c.getLong(3),
                        unread = 0
                    )
                }
            }
        }
        return result.values.map { it.copy(unread = unreadCount[it.threadId] ?: 0) }
    }

    /** Ujumbe wote wa mazungumzo moja, wa zamani kwanza. */
    fun getMessages(context: Context, threadId: Long): List<Message> {
        val list = ArrayList<Message>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(
                Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.DATE,
                Telephony.Sms.TYPE, Telephony.Sms.SUBSCRIPTION_ID, Telephony.Sms.STATUS
            ),
            "${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()),
            "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                list.add(Message(c.getLong(0), c.getString(1) ?: "", c.getLong(2), c.getInt(3), c.getInt(4),
                    if (c.isNull(5)) Telephony.Sms.STATUS_NONE else c.getInt(5)))
            }
        }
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
                if (Prefs.isPrivate(context, address)) continue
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

    fun deleteThread(context: Context, threadId: Long): Boolean {
        if (!isDefaultSmsApp(context)) return false
        return try {
            context.contentResolver.delete(
                Uri.withAppendedPath(Telephony.Threads.CONTENT_URI, threadId.toString()), null, null
            ) > 0
        } catch (_: Exception) { false }
    }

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

    fun clearNameCache() = nameCache.clear()
}
