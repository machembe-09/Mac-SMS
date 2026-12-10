package tz.mac.sms

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class ConversationActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_ADDRESS = "address"
    }

    private var threadId = -1L
    private var address = ""
    private lateinit var list: RecyclerView
    private lateinit var input: EditText
    private lateinit var counter: TextView
    private lateinit var simButton: Button
    private var sims: List<SimInfo> = emptyList()
    private var selectedSim: SimInfo? = null
    private var isPrivate = false
    private val adapter = MessageAdapter()
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val reload = Runnable { load() }
    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            main.removeCallbacks(reload)
            main.postDelayed(reload, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_conversation)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        list = findViewById(R.id.messageList)
        input = findViewById(R.id.messageInput)
        counter = findViewById(R.id.charCounter)
        list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.adapter = adapter

        setupPaging()
        simButton = findViewById(R.id.simButton)
        simButton.setOnClickListener { switchSim() }

        if (!readIntent(intent)) return
        setupSims()

        findViewById<ImageButton>(R.id.sendButton).setOnClickListener { send() }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = updateCounter()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (readIntent(intent)) load()
    }

    /**
     * Hufungua kutoka ndani ya app, au kutoka kiungo cha sms:/smsto: cha app nyingine.
     * Hurudisha false kama mazungumzo ni ya Private na nenosiri linahitajika kwanza. */
    private fun readIntent(i: Intent): Boolean {
        address = i.getStringExtra(EXTRA_ADDRESS) ?: ""
        threadId = i.getLongExtra(EXTRA_THREAD_ID, -1L)

        if (address.isEmpty() && i.data != null) {
            address = (i.data?.schemeSpecificPart ?: "").substringBefore('?').trim()
        }
        val prefill = i.getStringExtra("sms_body") ?: i.getStringExtra(Intent.EXTRA_TEXT)
        if (!prefill.isNullOrEmpty() && input.text.isEmpty()) input.setText(prefill)

        isPrivate = address.isNotEmpty() && Prefs.isPrivate(this, address)
        if (isPrivate && !PrivateLock.isUnlocked()) {
            startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CONVERSATION)
                .putExtra(EXTRA_THREAD_ID, threadId)
                .putExtra(EXTRA_ADDRESS, address))
            finish()
            return false
        }
        if (isPrivate) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        if (threadId < 0 && address.isNotEmpty()) {
            threadId = SmsRepository.threadIdFor(this, address)
        }
        title = if (address.isNotEmpty()) SmsRepository.contactName(this, address) else getString(R.string.app_name)
        supportActionBar?.subtitle = if (title != address) address else null
        return true
    }

    // ---------- SIM mbili ----------
    private fun setupSims() {
        sims = SimHelper.activeSims(this)
        selectedSim = SimHelper.preferredSim(this, sims)
        updateSimButton()
    }

    private fun updateSimButton() {
        val sim = selectedSim
        simButton.visibility = if (sims.size >= 2 && sim != null) View.VISIBLE else View.GONE
        if (sim != null) simButton.text = SimHelper.shortLabel(sim)
    }

    /** Kubonyeza kitufe cha SIM kunabadilisha kati ya SIM 1 na SIM 2. */
    private fun switchSim() {
        if (sims.size < 2) return
        val i = sims.indexOf(selectedSim)
        selectedSim = sims[(i + 1) % sims.size]
        updateSimButton()
        Toast.makeText(this, getString(R.string.sim_selected, selectedSim?.label ?: ""), Toast.LENGTH_SHORT).show()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (isPrivate) PrivateLock.touch()
    }

    override fun onResume() {
        super.onResume()
        if (isPrivate && !PrivateLock.isUnlocked()) {
            // Muda umeisha — funga mazungumzo ya siri
            startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CONVERSATION)
                .putExtra(EXTRA_THREAD_ID, threadId)
                .putExtra(EXTRA_ADDRESS, address))
            finish()
            return
        }
        applyInputSettings()
        contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        load()
    }

    /** Ukubwa/mtindo wa maandishi na "Enter inatuma" kutoka kwenye Mipangilio. */
    /** Rangi, mandharinyuma na mtindo kutoka Mapambo. */
    private fun applyLook() {
        val p = Look.palette(this)
        val d = resources.displayMetrics.density
        Look.styleBars(this)
        findViewById<View>(R.id.chatRoot).background = Look.background(this, chat = true)
        findViewById<View>(R.id.inputBar).setBackgroundColor(android.graphics.Color.TRANSPARENT)
        input.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 24 * d; setColor(p.inputBg)
        }
        input.setTextColor(p.inputText)
        input.setHintTextColor(Look.alpha(p.inputText, 0x90))
        val send = findViewById<ImageButton>(R.id.sendButton)
        send.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(p.send)
        }
        send.setColorFilter(Look.onColor(p.send))
        counter.setTextColor(Look.alpha(Look.onColor(p.inputBg).let { if (p.dark) android.graphics.Color.WHITE else it }, 0xB0))
        adapter.notifyDataSetChanged()
    }

    private fun applyInputSettings() {
        applyLook()
        Style.apply(input, 15f)
        if (Prefs.enterSends(this)) {
            input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            input.setHorizontallyScrolling(false)
            input.maxLines = 5
            input.setOnEditorActionListener { _, actionId, event ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND ||
                    (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                        event.action == android.view.KeyEvent.ACTION_DOWN)
                ) { send(); true } else false
            }
        } else {
            input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_NONE
            input.maxLines = 5
            input.setOnEditorActionListener(null)
        }
        updateCounter()
    }

    override fun onPause() {
        super.onPause()
        try { contentResolver.unregisterContentObserver(observer) } catch (_: Exception) { }
    }

    // Ujumbe 300 wa mwisho kwanza; ukisogeza juu kabisa, 300 zaidi zinapakiwa
    private var pageLimit = 300
    private var loadingMore = false
    private var hasMore = false

    private fun load(keepPosition: Boolean = false) {
        if (threadId < 0) return
        val tid = threadId
        val limit = pageLimit
        io.execute {
            val msgs = try { SmsRepository.getMessages(this, tid, limit) } catch (_: SecurityException) { emptyList() }
            SmsRepository.markRead(this, tid)
            main.post {
                val before = adapter.itemCount
                val lm = list.layoutManager as LinearLayoutManager
                val firstVisible = lm.findFirstVisibleItemPosition()
                val atBottom = lm.findLastVisibleItemPosition() >= before - 2
                adapter.submit(msgs)
                hasMore = msgs.size >= limit
                if (keepPosition) {
                    // baki ulipokuwa baada ya kuongeza ujumbe wa zamani juu
                    lm.scrollToPositionWithOffset(firstVisible + (msgs.size - before), 0)
                } else if (atBottom || before == 0) {
                    if (msgs.isNotEmpty()) list.scrollToPosition(msgs.size - 1)
                }
                loadingMore = false
                Notifier.cancel(this, tid)
            }
        }
    }

    private fun setupPaging() {
        list.setHasFixedSize(false)
        list.itemAnimator = null
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as LinearLayoutManager
                if (dy < 0 && hasMore && !loadingMore && lm.findFirstVisibleItemPosition() <= 5) {
                    loadingMore = true
                    pageLimit += 300
                    load(keepPosition = true)
                }
            }
        })
    }

    private fun send() {
        var text = input.text.toString()
        if (text.isBlank() || address.isEmpty()) return
        val sig = Prefs.signature(this)
        if (sig.isNotEmpty() && !text.trimEnd().endsWith(sig)) text = text.trimEnd() + "\n" + sig
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, R.string.no_send_permission, Toast.LENGTH_LONG).show()
            return
        }
        try {
            SmsSender.send(this, address, text, selectedSim?.subId)
            input.setText("")
            if (!SmsRepository.isDefaultSmsApp(this)) {
                Toast.makeText(this, R.string.sent_not_default, Toast.LENGTH_SHORT).show()
            }
            main.postDelayed({ load() }, 400)
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.send_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    /** Huonyesha herufi zilizobaki na idadi ya SMS (160 kwa SMS moja, 153 kwa kila kipande). */
    private fun updateCounter() {
        val len = input.text.length
        if (len == 0 || !Prefs.showCounter(this)) { counter.visibility = View.GONE; return }
        val parts = if (len <= 160) 1 else (len + 152) / 153
        val perPart = if (parts == 1) 160 else 153
        val left = parts * perPart - len
        counter.visibility = View.VISIBLE
        counter.text = if (parts > 1) "$left / $parts" else "$left"
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    inner class MessageAdapter : RecyclerView.Adapter<MessageAdapter.VH>() {
        private var items: List<Message> = emptyList()
        private val timeFmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())

        fun submit(newItems: List<Message>) {
            items = newItems
            notifyDataSetChanged()
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val row: LinearLayout = v as LinearLayout
            val bubble: LinearLayout = v.findViewById(R.id.bubble)
            val body: TextView = v.findViewById(R.id.body)
            val meta: TextView = v.findViewById(R.id.meta)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val m = items[position]
            h.body.text = m.body
            val status = when (m.type) {
                Telephony.Sms.MESSAGE_TYPE_OUTBOX, Telephony.Sms.MESSAGE_TYPE_QUEUED -> " · " + getString(R.string.status_sending)
                Telephony.Sms.MESSAGE_TYPE_FAILED -> " · " + getString(R.string.status_failed)
                Telephony.Sms.MESSAGE_TYPE_SENT -> when (m.status) {
                    Telephony.Sms.STATUS_COMPLETE -> " · " + getString(R.string.delivered)
                    Telephony.Sms.STATUS_FAILED -> " · " + getString(R.string.delivery_failed)
                    else -> " · " + getString(R.string.sent_check)
                }
                else -> ""
            }
            val simLabel = if (sims.size >= 2) sims.firstOrNull { it.subId == m.subId }
                ?.let { " · " + SimHelper.shortLabel(it) } ?: "" else ""
            h.meta.text = timeFmt.format(Date(m.date)) + simLabel + status
            val failed = m.type == Telephony.Sms.MESSAGE_TYPE_FAILED
            Bind.message(h.row, h.bubble, h.body, h.meta, m.isIncoming, failed)
            if (failed) {
                h.itemView.setOnClickListener {
                    SmsSender.deleteMessage(this@ConversationActivity, m.id)
                    SmsSender.send(this@ConversationActivity, address, m.body, selectedSim?.subId)
                    Toast.makeText(this@ConversationActivity, R.string.resending, Toast.LENGTH_SHORT).show()
                }
            } else {
                h.itemView.setOnClickListener(null)
            }
        }
    }
}
