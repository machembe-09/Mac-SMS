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
import androidx.appcompat.app.AlertDialog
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
        /** true = mazungumzo ya Private (kutoka ⋮ → Private tu). Vinginevyo ni ya kawaida. */
        const val EXTRA_PRIVATE_MODE = "private_mode"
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

    // Ruhusa ya kupiga simu moja kwa moja; ikikataliwa, simu inafunguka na namba tayari
    // Baada ya kuhifadhi kwenye Contacts: jina jipya lionekane papo hapo
    private val addContact =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
            SmsRepository.clearNameCache()
            updateTitle()
        }

    private val callPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) callNow() else dialFallback()
        }
    private val main = Handler(Looper.getMainLooper())

    private val reload = Runnable { load() }
    private val privateListener: () -> Unit = {
        main.removeCallbacks(reload); main.postDelayed(reload, 150)
    }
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

        // Kiungo kama "sms:+255712345678?body=Habari" (app ya mauzo, kivinjari, WhatsApp n.k.)
        var bodyFromLink: String? = null
        if (address.isEmpty() && i.data != null) {
            val ssp = i.data?.schemeSpecificPart ?: ""
            address = ssp.substringBefore('?').trim().trimStart('/')
                .split(',', ';').firstOrNull()?.trim() ?: ""
            if (ssp.contains('?')) {
                bodyFromLink = ssp.substringAfter('?').split('&')
                    .firstOrNull { it.startsWith("body=", ignoreCase = true) }
                    ?.substringAfter('=')
                    ?.let { try { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { it } }
            }
        }
        val prefill = i.getStringExtra("sms_body") ?: i.getStringExtra(Intent.EXTRA_TEXT) ?: bodyFromLink
        if (!prefill.isNullOrEmpty() && input.text.isEmpty()) input.setText(prefill)

        // Hali ya Private inapatikana TU ikifunguliwa kutoka ndani ya Private (⋮ → Private).
        // Namba ya Private ikifunguliwa kutoka nje (Phonebook, Call logs, app nyingine) inaonyesha
        // mazungumzo yake ya KAWAIDA tu, bila nenosiri na bila ujumbe wa Private.
        isPrivate = i.getBooleanExtra(EXTRA_PRIVATE_MODE, false) &&
            address.isNotEmpty() && Prefs.isPrivate(this, address)
        if (isPrivate && !PrivateLock.isUnlocked()) {
            goToNormalList()
            return false
        }
        if (isPrivate) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        if (!isPrivate && threadId < 0 && address.isNotEmpty()) {
            threadId = SmsRepository.threadIdFor(this, address)
        }
        updateTitle()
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
            // Muda wa Private umeisha: rudi kwenye ujumbe wa kawaida (Private inafunguliwa kwa ⋮ → Private tu)
            goToNormalList()
            return
        }
        applyInputSettings()
        if (isPrivate) PrivateStore.addListener(privateListener)
        else contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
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
        PrivateStore.removeListener(privateListener)
    }

    // Ujumbe 300 wa mwisho kwanza; ukisogeza juu kabisa, 300 zaidi zinapakiwa
    private var pageLimit = 300
    private var loadingMore = false
    private var hasMore = false

    private fun load(keepPosition: Boolean = false) {
        val priv = isPrivate
        if (!priv && threadId < 0) return
        val tid0 = threadId
        val addr = address
        val limit = pageLimit
        io.execute {
            val tid = if (priv) SmsRepository.threadIdFor(this, addr) else tid0
            val msgs = try {
                if (priv) PrivateStore.messages(this, addr, limit) else SmsRepository.getMessages(this, tid, limit)
            } catch (_: SecurityException) { emptyList() }
            if (priv) PrivateStore.markRead(this, addr) else SmsRepository.markRead(this, tid)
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
        // Bila kuwa app ya msingi, Android ingeuhifadhi ujumbe wa Private kwenye hifadhi ya simu
        if (isPrivate && !SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show(); return
        }
        try {
            SmsSender.send(this, address, text, selectedSim?.subId, privateMode = isPrivate)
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

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menuInflater.inflate(R.menu.conversation_menu, menu)
        // Majina kama "AirtelMoney" hayawezi kupigiwa simu
        menu.findItem(R.id.action_call)?.isVisible = canCall()
        menu.findItem(R.id.action_add_contact)?.isVisible = isUnknownNumber()
        Look.tintMenu(this, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        if (item.itemId == R.id.action_call) { startCall(); return true }
        if (item.itemId == R.id.action_add_contact) { saveContact(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun goToNormalList() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun updateTitle() {
        title = if (address.isNotEmpty()) SmsRepository.contactName(this, address) else getString(R.string.app_name)
        supportActionBar?.subtitle = if (title != address) address else null
        invalidateOptionsMenu()
    }

    /** Namba bila jina: inaweza kuhifadhiwa kwenye Contacts. */
    private fun isUnknownNumber() = canCall() && SmsRepository.contactName(this, address) == address

    private fun saveContact() {
        val i = Intent(android.provider.ContactsContract.Intents.Insert.ACTION)
            .setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, address)
            .putExtra("finishActivityOnSaveCompleted", true)
        // Mac-Contacts kwanza; kama haipo, app ya anwani ya simu
        try { addContact.launch(Intent(i).setPackage("tz.mac.contacts")); return } catch (_: Exception) { }
        try { addContact.launch(i) } catch (_: Exception) {
            Toast.makeText(this, R.string.add_contact_failed, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Kupiga simu ----------
    private fun canCall() = address.isNotBlank() && address.none { it.isLetter() } && !address.contains(",")

    private fun startCall() {
        if (!canCall()) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED
        ) callNow() else callPermission.launch(Manifest.permission.CALL_PHONE)
    }

    /** Inapiga simu papo hapo, kwa SIM iliyochaguliwa kwenye mazungumzo haya (kama ipo). */
    @android.annotation.SuppressLint("MissingPermission")
    private fun callNow() {
        val intent = Intent(Intent.ACTION_CALL, android.net.Uri.fromParts("tel", address, null))
        selectedSim?.let { sim ->
            try {
                val telecom = getSystemService(android.telecom.TelecomManager::class.java)
                val tm = getSystemService(android.telephony.TelephonyManager::class.java)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && telecom != null && tm != null) {
                    telecom.callCapablePhoneAccounts
                        .firstOrNull { tm.getSubscriptionId(it) == sim.subId }
                        ?.let { intent.putExtra(android.telecom.TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
                }
            } catch (_: Exception) { }
        }
        try { startActivity(intent) } catch (_: Exception) { dialFallback() }
    }

    private fun dialFallback() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", address, null)))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.call_failed, Toast.LENGTH_SHORT).show()
        }
    }

    inner class MessageAdapter : RecyclerView.Adapter<MessageAdapter.VH>() {
        private var items: List<Message> = emptyList()
        private val timeFmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())

        fun submit(newItems: List<Message>) {
            items = newItems
            waits = Retry.waiting(this@ConversationActivity)
            notifyDataSetChanged()
        }
        /** Zilizoshindikana zinazosubiri kujaribiwa tena, na muda wa jaribio lijalo */
        private var waits: Map<String, Long> = emptyMap()
        private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())

        // ---------- Kuchagua kwa mkupuo ----------
        val selected = LinkedHashSet<Long>()
        var selectMode = false; private set
        fun startSelection(m: Message) {
            selectMode = true; selected.clear(); selected.add(m.id)
            notifyDataSetChanged(); onMsgSelectionChanged()
        }
        fun toggle(m: Message) {
            if (!selected.add(m.id)) selected.remove(m.id)
            if (selected.isEmpty()) selectMode = false
            notifyDataSetChanged(); onMsgSelectionChanged()
        }
        fun selectAll() { items.forEach { selected.add(it.id) }; notifyDataSetChanged(); onMsgSelectionChanged() }
        fun clearSelection() { selectMode = false; selected.clear(); notifyDataSetChanged(); onMsgSelectionChanged() }
        fun selectedMessages(): List<Message> = items.filter { selected.contains(it.id) }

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
                Telephony.Sms.MESSAGE_TYPE_FAILED -> " · " + (waits[keyOf(m)]?.let { getString(R.string.status_retry, hm.format(Date(maxOf(it, System.currentTimeMillis())))) } ?: getString(R.string.status_failed))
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
            val sel = selectMode && selected.contains(m.id)
            h.itemView.setBackgroundColor(
                if (sel) Look.alpha(Look.palette(this@ConversationActivity).fab, 0x55) else android.graphics.Color.TRANSPARENT
            )
            h.itemView.setOnClickListener {
                if (selectMode) {
                    toggle(m)
                } else if (failed && Retry.now(this@ConversationActivity, keyOf(m))) {
                    Toast.makeText(this@ConversationActivity, R.string.resending, Toast.LENGTH_SHORT).show()
                } else if (failed) {
                    if (isPrivate) PrivateStore.delete(this@ConversationActivity, m.id)
                    else SmsSender.deleteMessage(this@ConversationActivity, m.id)
                    SmsSender.send(this@ConversationActivity, address, m.body, selectedSim?.subId, privateMode = isPrivate)
                    Toast.makeText(this@ConversationActivity, R.string.resending, Toast.LENGTH_SHORT).show()
                }
            }
            h.itemView.setOnLongClickListener { if (selectMode) toggle(m) else messageOptions(m); true }
        }
    }

    /** Uki-hold ujumbe: nakili, sambaza, shiriki, tuma tena (ulioshindikana), futa. */
    private fun keyOf(m: Message) = if (isPrivate) PrivateStore.uriFor(m.id)
        else android.net.Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, m.id.toString()).toString()

    private fun messageOptions(m: Message) {
        val opts = ArrayList<String>()
        opts.add(getString(R.string.copy))
        opts.add(getString(R.string.forward))
        opts.add(getString(R.string.share))
        if (m.type == Telephony.Sms.MESSAGE_TYPE_FAILED) opts.add(getString(R.string.resend))
        if (m.type == Telephony.Sms.MESSAGE_TYPE_FAILED && Retry.waiting(this).containsKey(keyOf(m))) opts.add(getString(R.string.retry_stop))
        opts.add(getString(R.string.select))
        opts.add(getString(R.string.delete_message))
        AlertDialog.Builder(this)
            .setItems(opts.toTypedArray()) { _, which ->
                when (opts[which]) {
                    getString(R.string.select) -> adapter.startSelection(m)
                    getString(R.string.copy) -> {
                        getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("sms", m.body))
                        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
                    }
                    getString(R.string.forward) ->
                        startActivity(Intent(this, NewMessageActivity::class.java).putExtra(Intent.EXTRA_TEXT, m.body))
                    getString(R.string.share) -> {
                        val s = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.body)
                        try { startActivity(Intent.createChooser(s, getString(R.string.share))) } catch (_: Exception) { }
                    }
                    getString(R.string.retry_stop) -> { Retry.drop(this, keyOf(m)); main.postDelayed({ load() }, 200) }
                    getString(R.string.resend) -> if (Retry.now(this, keyOf(m))) {
                        Toast.makeText(this, R.string.resending, Toast.LENGTH_SHORT).show(); main.postDelayed({ load() }, 400)
                    } else {
                        if (isPrivate) PrivateStore.delete(this, m.id) else SmsSender.deleteMessage(this, m.id)
                        SmsSender.send(this, address, m.body, selectedSim?.subId, privateMode = isPrivate)
                        Toast.makeText(this, R.string.resending, Toast.LENGTH_SHORT).show()
                        main.postDelayed({ load() }, 400)
                    }
                    getString(R.string.delete_message) -> confirmDeleteMessage(m)
                }
            }
            .show()
    }

    // ---------- Kuchagua ujumbe mingi kwa mkupuo ----------
    private var cab: androidx.appcompat.view.ActionMode? = null

    private fun onMsgSelectionChanged() {
        if (!adapter.selectMode) { cab?.finish(); return }
        if (cab == null) cab = startSupportActionMode(cabCallback)
        cab?.title = adapter.selected.size.toString()
    }

    private val cabCallback = object : androidx.appcompat.view.ActionMode.Callback {
        override fun onCreateActionMode(mode: androidx.appcompat.view.ActionMode, menu: android.view.Menu): Boolean {
            mode.menuInflater.inflate(R.menu.cab_select, menu); return true
        }
        override fun onPrepareActionMode(mode: androidx.appcompat.view.ActionMode, menu: android.view.Menu) = false
        override fun onActionItemClicked(mode: androidx.appcompat.view.ActionMode, item: MenuItem): Boolean =
            when (item.itemId) {
                R.id.cab_select_all -> { adapter.selectAll(); true }
                R.id.cab_delete -> { confirmBulkDeleteMessages(); true }
                else -> false
            }
        override fun onDestroyActionMode(mode: androidx.appcompat.view.ActionMode) {
            cab = null
            if (adapter.selectMode) adapter.clearSelection()
        }
    }

    private fun confirmBulkDeleteMessages() {
        if (!isPrivate && !SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show(); return
        }
        val ids = adapter.selectedMessages().map { it.id }
        if (ids.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_selected_title, ids.size))
            .setMessage(getString(R.string.delete_selected_msg_body, ids.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                cab?.finish()
                io.execute {
                    ids.forEach { if (isPrivate) PrivateStore.delete(this, it) else SmsSender.deleteMessage(this, it) }
                    main.post { load() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteMessage(m: Message) {
        if (!isPrivate && !SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show(); return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_message)
            .setMessage(R.string.delete_message_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                if (isPrivate) PrivateStore.delete(this, m.id) else SmsSender.deleteMessage(this, m.id)
                main.postDelayed({ load() }, 150)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
