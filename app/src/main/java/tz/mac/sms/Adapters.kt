package tz.mac.sms

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.format.DateUtils
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

private fun relative(date: Long): CharSequence = DateUtils.getRelativeTimeSpanString(
    date, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE
)

private fun initial(name: String) = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"

class RowVH(v: View) : RecyclerView.ViewHolder(v) {
    val avatar: TextView = v.findViewById(R.id.avatar)
    val name: TextView = v.findViewById(R.id.name)
    val snippet: TextView = v.findViewById(R.id.snippet)
    val date: TextView = v.findViewById(R.id.date)
    val badge: TextView = v.findViewById(R.id.unreadBadge)
}

/** Orodha ya mazungumzo — inatumika kwenye skrini kuu na kwenye Private. */
class ThreadAdapter(
    private val onClick: (Conversation) -> Unit,
    private val onLongClick: (Conversation) -> Unit
) : RecyclerView.Adapter<RowVH>() {
    private var items: List<Conversation> = emptyList()

    fun submit(newItems: List<Conversation>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        RowVH(LayoutInflater.from(parent.context).inflate(R.layout.item_thread, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: RowVH, position: Int) {
        val t = items[position]
        h.name.text = t.name
        h.avatar.text = initial(t.name)
        h.snippet.text = t.snippet
        h.date.text = relative(t.date)
        val bold = t.unread > 0
        Style.apply(h.name, 16f, bold)
        Style.apply(h.snippet, 14f, bold)
        Style.apply(h.date, 12f)
        Style.apply(h.avatar, 18f, true)
        h.badge.visibility = if (bold) View.VISIBLE else View.GONE
        h.badge.text = t.unread.toString()
        h.itemView.setOnClickListener { onClick(t) }
        h.itemView.setOnLongClickListener { onLongClick(t); true }
    }
}

/** Matokeo ya kutafuta, neno lililotafutwa likiwa limekolezwa. */
class SearchAdapter(private val onClick: (SearchResult) -> Unit) : RecyclerView.Adapter<RowVH>() {
    private var items: List<SearchResult> = emptyList()
    private var query = ""

    fun submit(newItems: List<SearchResult>, q: String) {
        items = newItems
        query = q
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        RowVH(LayoutInflater.from(parent.context).inflate(R.layout.item_thread, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: RowVH, position: Int) {
        val r = items[position]
        h.name.text = highlight(r.name)
        h.avatar.text = initial(r.name)
        h.snippet.maxLines = 3
        h.snippet.text = highlight(snippetAround(r.body))
        Style.apply(h.name, 16f)
        Style.apply(h.snippet, 14f)
        Style.apply(h.date, 12f)
        Style.apply(h.avatar, 18f, true)
        h.date.text = relative(r.date)
        h.badge.visibility = View.GONE
        h.itemView.setOnClickListener { onClick(r) }
    }

    /** Huonyesha sehemu ya ujumbe inayozunguka neno lililotafutwa. */
    private fun snippetAround(body: String): String {
        val i = body.indexOf(query, ignoreCase = true)
        if (i <= 40) return body
        return "…" + body.substring(i - 30)
    }

    private fun highlight(text: String): CharSequence {
        if (query.isEmpty()) return text
        val s = SpannableString(text)
        var start = text.indexOf(query, ignoreCase = true)
        while (start >= 0) {
            s.setSpan(StyleSpan(Typeface.BOLD), start, start + query.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            start = text.indexOf(query, start + query.length, ignoreCase = true)
        }
        return s
    }
}
