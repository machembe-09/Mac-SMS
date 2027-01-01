package tz.mac.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var list: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var defaultBanner: View
    private lateinit var tabs: com.google.android.material.tabs.TabLayout
    private var all: List<Conversation> = emptyList() // makundi yote
    @Volatile private var syncing = false
    private val adapter = ThreadAdapter(
        onClick = { openConversation(it.threadId, it.address) },
        onLongClick = { threadOptions(it) }
    )
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Ujumbe ukibadilika, subiri kidogo kisha pakia mara moja tu (si kwa kila badiliko)
    private val reload = Runnable { load() }
    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            main.removeCallbacks(reload)
            main.postDelayed(reload, 300)
        }
    }
    @Volatile private var loading = false
    @Volatile private var loadAgain = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            SmsRepository.clearNameCache()
            load()
        }

    private val defaultAppLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            updateBanner()
            askPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        list = findViewById(R.id.threadList)
        emptyText = findViewById(R.id.emptyText)
        defaultBanner = findViewById(R.id.defaultBanner)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.setHasFixedSize(true)
        list.itemAnimator = null
        list.setItemViewCacheSize(20)
        // Onyesha orodha ya mwisho papo hapo; mpya inapakiwa nyuma
        setupTabs()
        SmsRepository.lastNormal?.let { all = it; showTab() }
        adapter.onSelectChange = { onSelectionChanged() }
        setupSwipe()

        findViewById<Button>(R.id.makeDefaultButton).setOnClickListener { requestDefaultApp() }
        findViewById<FloatingActionButton>(R.id.newMessageFab).setOnClickListener {
            startActivity(Intent(this, NewMessageActivity::class.java))
        }

        askPermissions()
    }

    override fun onResume() {
        super.onResume()
        PrivateLock.lock() // ukirudi skrini kuu, Private inajifunga
        updateBanner()
        applyLook()
        contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        load()
        syncOffice()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(observer)
    }

    /** Hukagua tena ukirudi kutoka kwenye dirisha la kuchagua app ya msingi. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) updateBanner()
    }

    // ---------- Menyu ----------
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        Look.tintMenu(this, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> startActivity(Intent(this, SearchActivity::class.java))
            R.id.action_private -> startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_PRIVATE_LIST))
            R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
            R.id.action_install -> InstallHelper.showDialog(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // ---------- Ruhusa na app ya msingi ----------
    private fun askPermissions() {
        val perms = mutableListOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Omba zile tu ambazo bado hazijatolewa (kuomba kila mara kunafanya app ipakie mara mbili)
        val missing = perms.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(this, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }

    private fun updateBanner() {
        defaultBanner.visibility =
            if (SmsRepository.isDefaultSmsApp(this)) View.GONE else View.VISIBLE
    }

    private fun requestDefaultApp() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_SMS)
        } else {
            Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
        }
        defaultAppLauncher.launch(intent)
    }

    // ---------- Makundi: Binafsi, Wateja, Wasambazaji na Wafanyakazi ----------
    private fun setupTabs() {
        tabs = findViewById(R.id.tabs)
        for (i in 0..3) tabs.addTab(tabs.newTab(), i, i == Office.tab(this))
        tabs.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                Office.setTab(this@MainActivity, tab.position)
                if (adapter.selectMode) adapter.clearSelection()
                showTab()
                list.scrollToPosition(0)
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) { list.scrollToPosition(0) }
        })
    }

    private fun showTab() {
        val group = Office.checker(this)
        val g = all.groupBy { group(it.address) }
        val on = Office.tab(this).coerceIn(0, 3)
        // Asiye kwenye Contacts aonekane kwa jina lake la Mac POS
        val shown = (g[on] ?: emptyList()).map { t ->
            if (on == Office.PERSONAL || t.name != t.address) return@map t
            val k = Prefs.normalize(t.address)
            val n = when (on) { Office.SUPPLIERS -> Office.suppliers(this)[k]; Office.STAFF -> Office.staff(this)[k]; else -> Callers.find(this, t.address)?.name }
            if (n.isNullOrBlank()) t else t.copy(name = n)
        }
        adapter.submit(shown)
        listOf(R.string.tab_personal, R.string.tab_office, R.string.tab_suppliers, R.string.tab_staff).forEachIndexed { i, res ->
            val n = g[i]?.sumOf { it.unread } ?: 0
            tabs.getTabAt(i)?.text = getString(res) + if (n > 0) " • $n" else ""
        }
        emptyText.setText(when (on) { Office.CUSTOMERS -> R.string.empty_office; Office.SUPPLIERS -> R.string.empty_suppliers; Office.STAFF -> R.string.empty_staff; else -> R.string.empty })
        emptyText.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    /** Orodha ya wateja inapakuliwa nyuma; ikibadilika mazungumzo yanapangwa upya. */
    private fun syncOffice() {
        if (syncing) return
        syncing = true
        val app = applicationContext
        Thread {
            val changed = try { Office.sync(app) } catch (_: Exception) { false }
            syncing = false
            if (changed) main.post { if (!isDestroyed) showTab() }
        }.start()
    }

    private val moveLabels = listOf(R.string.move_to_personal, R.string.move_to_office, R.string.move_to_suppliers, R.string.move_to_staff)

    private fun moveGroup(l: List<Conversation>, group: Int) {
        val ok = l.filter { !it.address.contains(",") } // mazungumzo ya watu wengi hubaki Binafsi
        if (ok.isEmpty()) return
        Office.move(this, ok.map { it.address }, group)
        val who = if (ok.size == 1) ok[0].name else getString(R.string.n_conversations, ok.size)
        val msg = listOf(R.string.moved_to_personal, R.string.moved_to_office, R.string.moved_to_suppliers, R.string.moved_to_staff)[group]
        Toast.makeText(this, getString(msg, who), Toast.LENGTH_SHORT).show()
        showTab()
    }

    /** Uliowachagua kwa mkupuo wahamishwe pamoja. */
    private fun moveSelected() {
        val sel = adapter.selectedItems(); if (sel.isEmpty()) return
        val to = (0..3).filter { it != Office.tab(this) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.n_conversations, sel.size))
            .setItems(to.map { getString(moveLabels[it]) }.toTypedArray()) { _, w -> cab?.finish(); moveGroup(sel, to[w]) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------- Orodha ----------
    private fun load() {
        if (loading) { loadAgain = true; return }
        loading = true
        io.execute {
            val threads = try {
                PrivateStore.migrateIfNeeded(this)
                SmsRepository.getThreads(this, Filter.NORMAL)
            } catch (_: SecurityException) { emptyList() }
            main.post {
                all = threads
                showTab()
                loading = false
                if (loadAgain) { loadAgain = false; load() }
            }
        }
    }

    private fun newMessageDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.hint_number)
            inputType = InputType.TYPE_CLASS_PHONE
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.new_message)
            .setView(input)
            .setPositiveButton(R.string.continue_) { _, _ ->
                val number = input.text.toString().trim()
                if (number.isEmpty()) return@setPositiveButton
                if (Prefs.isPrivate(this, number)) {
                    // Namba ya Private inafunguliwa kwa nenosiri tu
                    startActivity(Intent(this, LockActivity::class.java)
                        .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CONVERSATION)
                        .putExtra(ConversationActivity.EXTRA_ADDRESS, number))
                } else openConversation(-1L, number)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openConversation(threadId: Long, address: String) {
        startActivity(
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_THREAD_ID, threadId)
                .putExtra(ConversationActivity.EXTRA_ADDRESS, address)
        )
    }

    private fun threadOptions(t: Conversation) {
        val unknown = SmsRepository.contactMap(this)[Prefs.normalize(t.address)] == null && t.address.none { it.isLetter() } && !t.address.contains(",")
        val single = !t.address.contains(",")
        val blocked = single && Prefs.isBlocked(this, t.address)
        val now = Office.checker(this)(t.address)
        val options = mutableListOf(getString(R.string.select))
        if (single) moveLabels.forEachIndexed { g, r -> if (g != now) options.add(getString(r)) }
        options.add(getString(R.string.move_to_private))
        if (single) options.add(getString(if (blocked) R.string.unblock_number else R.string.block_number))
        options.add(getString(R.string.delete_conversation))
        if (unknown) options.add(0, getString(R.string.add_contact))
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    getString(R.string.select) -> adapter.startSelection(t)
                    getString(R.string.add_contact) -> saveContact(t.address)
                    getString(R.string.move_to_office) -> moveGroup(listOf(t), Office.CUSTOMERS)
                    getString(R.string.move_to_suppliers) -> moveGroup(listOf(t), Office.SUPPLIERS)
                    getString(R.string.move_to_staff) -> moveGroup(listOf(t), Office.STAFF)
                    getString(R.string.move_to_personal) -> moveGroup(listOf(t), Office.PERSONAL)
                    getString(R.string.move_to_private) -> moveToPrivate(t.address)
                    getString(R.string.block_number) -> confirmBlock(t.address)
                    getString(R.string.unblock_number) -> {
                        Prefs.removeBlocked(this, t.address)
                        Toast.makeText(this, getString(R.string.unblocked_toast, t.name), Toast.LENGTH_SHORT).show()
                    }
                    else -> confirmDelete(t)
                }
            }
            .show()
    }

    // ---------- Kuchagua kwa mkupuo (ActionMode) ----------
    private var cab: androidx.appcompat.view.ActionMode? = null

    private fun onSelectionChanged() {
        if (!adapter.selectMode) { cab?.finish(); return }
        if (cab == null) cab = startSupportActionMode(cabCallback)
        cab?.title = adapter.selected.size.toString()
    }

    private val cabCallback = object : androidx.appcompat.view.ActionMode.Callback {
        override fun onCreateActionMode(mode: androidx.appcompat.view.ActionMode, menu: Menu): Boolean {
            mode.menuInflater.inflate(R.menu.cab_select, menu); return true
        }
        override fun onPrepareActionMode(mode: androidx.appcompat.view.ActionMode, menu: Menu) = false
        override fun onActionItemClicked(mode: androidx.appcompat.view.ActionMode, item: MenuItem): Boolean =
            when (item.itemId) {
                R.id.cab_select_all -> { adapter.selectAll(); true }
                R.id.cab_move -> { moveSelected(); true }
                R.id.cab_delete -> { confirmBulkDelete(); true }
                else -> false
            }
        override fun onDestroyActionMode(mode: androidx.appcompat.view.ActionMode) {
            cab = null
            if (adapter.selectMode) adapter.clearSelection()
        }
    }

    private fun confirmBulkDelete() {
        if (!SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show(); return
        }
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) return
        val ids = sel.map { it.threadId }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_selected_title, sel.size))
            .setMessage(R.string.delete_selected_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                cab?.finish()
                io.execute { ids.forEach { SmsRepository.deleteThread(this, it) }; main.post { load() } }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmBlock(address: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.block_title, address))
            .setMessage(R.string.block_body)
            .setPositiveButton(R.string.block) { _, _ ->
                Prefs.addBlocked(this, address)
                Toast.makeText(this, getString(R.string.blocked_toast, address), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private val addContact =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            SmsRepository.clearNameCache(); load()
        }

    private fun saveContact(address: String) {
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

    private fun moveToPrivate(address: String) {
        if (!Prefs.hasPassword(this)) {
            // Mara ya kwanza: weka nenosiri kwanza, kisha namba inahamishwa
            startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_PRIVATE_LIST)
                .putExtra(LockActivity.EXTRA_ADD_PRIVATE, address))
            return
        }
        if (!SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show(); return
        }
        io.execute {
            // Namba inaingia Private na ujumbe wake wa zamani unahamia Private
            PrivateStore.makePrivate(this, address)
            main.post {
                Toast.makeText(this, R.string.moved_to_private, Toast.LENGTH_SHORT).show()
                load()
            }
        }
    }

    /** Rangi na mandharinyuma kutoka Mapambo. */
    private fun applyLook() {
        val p = Look.palette(this)
        Look.styleBars(this)
        invalidateOptionsMenu()
        findViewById<View>(android.R.id.content).background = Look.background(this, chat = false)
        emptyText.setTextColor(p.summary)
        val fg = Look.onColor(p.toolbar)
        tabs.setBackgroundColor(p.toolbar)
        tabs.setTabTextColors(Look.alpha(fg, 190), fg)
        tabs.setSelectedTabIndicatorColor(if (p.fab == p.toolbar) fg else p.fab)
        findViewById<FloatingActionButton>(R.id.newMessageFab).apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(p.fab)
            imageTintList = android.content.res.ColorStateList.valueOf(Look.onColor(p.fab))
        }
    }

    // ---------- Kutelezesha (swipe) ----------
    private fun setupSwipe() {
        val callback = object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
            0, androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
        ) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder) = false

            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int {
                var dirs = 0
                if (Look.swipeLeft(this@MainActivity) != "none") dirs = dirs or androidx.recyclerview.widget.ItemTouchHelper.LEFT
                if (Look.swipeRight(this@MainActivity) != "none") dirs = dirs or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
                return dirs
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val t = adapter.itemAt(pos) ?: return
                val action = if (direction == androidx.recyclerview.widget.ItemTouchHelper.LEFT)
                    Look.swipeLeft(this@MainActivity) else Look.swipeRight(this@MainActivity)
                adapter.notifyItemChanged(pos) // rudisha mstari mahali pake
                when (action) {
                    "delete" -> confirmDelete(t)
                    "read" -> io.execute {
                        SmsRepository.markRead(this@MainActivity, t.threadId)
                        Notifier.cancel(this@MainActivity, t.threadId)
                        main.post { load() }
                    }
                    "private" -> moveToPrivate(t.address)
                }
            }

            override fun onChildDraw(
                c: android.graphics.Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, active: Boolean
            ) {
                if (dX != 0f) {
                    val action = if (dX < 0) Look.swipeLeft(this@MainActivity) else Look.swipeRight(this@MainActivity)
                    val v = vh.itemView
                    val color = when (action) {
                        "delete" -> 0xFFD92D20.toInt(); "private" -> 0xFF001B57.toInt(); else -> 0xFF0B7A35.toInt()
                    }
                    val paint = android.graphics.Paint().apply { this.color = color }
                    if (dX > 0) c.drawRect(v.left.toFloat(), v.top.toFloat(), v.left + dX, v.bottom.toFloat(), paint)
                    else c.drawRect(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat(), paint)
                    val label = when (action) {
                        "delete" -> getString(R.string.delete); "private" -> getString(R.string.private_title)
                        else -> getString(R.string.mark_read)
                    }
                    val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = android.graphics.Color.WHITE
                        textSize = 15 * resources.displayMetrics.scaledDensity
                        isFakeBoldText = true
                    }
                    val y = v.top + v.height / 2f + tp.textSize / 3
                    val pad = 24 * resources.displayMetrics.density
                    if (dX > 0) c.drawText(label, v.left + pad, y, tp)
                    else c.drawText(label, v.right - pad - tp.measureText(label), y, tp)
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, active)
            }
        }
        androidx.recyclerview.widget.ItemTouchHelper(callback).attachToRecyclerView(list)
    }

    private fun confirmDelete(t: Conversation) {
        if (!SmsRepository.isDefaultSmsApp(this)) {
            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, t.name))
            .setMessage(R.string.delete_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                io.execute {
                    val ok = SmsRepository.deleteThread(this, t.threadId)
                    main.post { if (!ok) Toast.makeText(this, R.string.delete_partly, Toast.LENGTH_LONG).show(); load() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
