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

/** Hupaka rangi, mtindo wa maandishi na duara la jina kwenye mstari mmoja wa orodha. */
object Bind {
    fun thread(h: RowVH, name: CharSequence, snippet: CharSequence, date: Long, unread: Int) {
        val c = h.itemView.context
        val p = Look.palette(c)
        val bold = unread > 0
        h.name.text = name
        h.snippet.text = snippet
        h.date.text = relative(date)
        Style.apply(h.name, 16f, bold)
        Style.apply(h.snippet, 14f, bold)
        Style.apply(h.date, 12f)
        Style.apply(h.avatar, 18f, true)
        h.name.setTextColor(p.name)
        h.snippet.setTextColor(p.summary)
        h.date.setTextColor(p.time)

        val style = Look.avatarStyle(c)
        if (style == AvatarDrawable.HIDDEN) {
            h.avatar.visibility = View.GONE
        } else {
            h.avatar.visibility = View.VISIBLE
            val ac = Look.avatarColorFor(c, name.toString())
            h.avatar.text = initial(name.toString())
            h.avatar.background = AvatarDrawable(style, ac, c.resources.displayMetrics.density)
            h.avatar.setTextColor(if (style == 2) ac else p.avatarText)
        }
        h.badge.visibility = if (bold) View.VISIBLE else View.GONE
        h.badge.text = unread.toString()
    }

    /** Kibubujiko kimoja cha ujumbe (kinatumika pia kwenye onyesho la Mapambo). */
    fun message(row: android.widget.LinearLayout, bubble: View, body: TextView, meta: TextView,
                incoming: Boolean, failed: Boolean = false) {
        val c = row.context
        val p = Look.palette(c)
        val bg = if (incoming) p.inBg else p.outBg
        val fg = if (incoming) p.inText else p.outText
        row.gravity = if (incoming) android.view.Gravity.START else android.view.Gravity.END
        val style = Look.bubbleStyle(c)
        bubble.background = BubbleDrawable(style, bg, incoming, c.resources.displayMetrics.density)
        // Mtindo wa "Mpaka tu" hauna rangi ndani: maandishi yachukue rangi ya mpaka
        val textColor = if (style == 7) bg else fg
        body.setTextColor(textColor)
        meta.setTextColor(if (failed) (if (Look.isDark(bg)) 0xFFFFA39B else 0xFFB42318).toInt() else Look.alpha(textColor, 0xB0))
        Style.apply(body, 15f)
        Style.apply(meta, 11f)
    }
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

    fun itemAt(position: Int): Conversation? = items.getOrNull(position)

    // ---------- Kuchagua kwa mkupuo ----------
    val selected = LinkedHashSet<String>()
    var selectMode = false; private set
    var onSelectChange: (() -> Unit)? = null

    fun startSelection(t: Conversation) {
        selectMode = true; selected.clear(); selected.add(t.address)
        notifyDataSetChanged(); onSelectChange?.invoke()
    }
    fun toggle(t: Conversation) {
        if (!selected.add(t.address)) selected.remove(t.address)
        if (selected.isEmpty()) selectMode = false
        notifyDataSetChanged(); onSelectChange?.invoke()
    }
    fun selectAll() { items.forEach { selected.add(it.address) }; notifyDataSetChanged(); onSelectChange?.invoke() }
    fun clearSelection() { selectMode = false; selected.clear(); notifyDataSetChanged(); onSelectChange?.invoke() }
    fun selectedItems(): List<Conversation> = items.filter { selected.contains(it.address) }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        RowVH(LayoutInflater.from(parent.context).inflate(R.layout.item_thread, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: RowVH, position: Int) {
        val t = items[position]
        Bind.thread(h, t.name, t.snippet, t.date, t.unread)
        val sel = selectMode && selected.contains(t.address)
        if (sel) {
            h.itemView.setBackgroundColor(Look.alpha(Look.palette(h.itemView.context).fab, 0x55))
        } else {
            // rudisha mandharinyuma ya kawaida (yenye athari ya kugusa)
            val ta = h.itemView.context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            h.itemView.background = ta.getDrawable(0); ta.recycle()
        }
        h.itemView.setOnClickListener { if (selectMode) toggle(t) else onClick(t) }
        h.itemView.setOnLongClickListener { if (selectMode) toggle(t) else onLongClick(t); true }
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
        Bind.thread(h, highlight(r.name), highlight(snippetAround(r.body)), r.date, 0)
        h.snippet.maxLines = 3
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
