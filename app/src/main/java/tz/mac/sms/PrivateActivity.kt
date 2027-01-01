package tz.mac.sms

import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.util.concurrent.Executors

/** Mazungumzo ya siri. Yanafunguliwa kwa nenosiri tu na hayaonekani kwenye skrini kuu. */
class PrivateActivity : AppCompatActivity() {

    private lateinit var emptyText: TextView
    private val adapter = ThreadAdapter(
        onClick = { open(it.threadId, it.address) },
        onLongClick = { options(it) }
    )
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = load()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Zuia picha za skrini na usionyeshe maudhui kwenye "recent apps"
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_private)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.private_title)

        emptyText = findViewById(R.id.emptyText)
        val list = findViewById<RecyclerView>(R.id.threadList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        adapter.onSelectChange = { onSelectionChanged() }
        findViewById<FloatingActionButton>(R.id.addFab).setOnClickListener {
            startActivity(Intent(this, NewMessageActivity::class.java)
                .putExtra(NewMessageActivity.EXTRA_FOR_PRIVATE, true))
        }
    }

    override fun onResume() {
        super.onResume()
        if (!PrivateLock.isUnlocked()) {
            startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_PRIVATE_LIST))
            finish()
            return
        }
        PrivateLock.touch()
        Look.styleBars(this)
        findViewById<View>(android.R.id.content).background = Look.background(this, chat = false)
        emptyText.setTextColor(Look.palette(this).summary)
        PrivateStore.addListener(storeListener)
        load()
    }

    private val storeListener: () -> Unit = { main.post { load() } }

    override fun onPause() {
        super.onPause()
        PrivateStore.removeListener(storeListener)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        PrivateLock.touch()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.private_menu, menu)
        Look.tintMenu(this, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.action_lock -> { PrivateLock.lock(); finish() }
            R.id.action_change_password -> startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CHANGE_PASSWORD))
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun load() {
        io.execute {
            val threads = try {
                PrivateStore.migrateIfNeeded(this)
                PrivateStore.threads(this)
            } catch (_: Exception) { emptyList() }
            main.post {
                adapter.submit(threads)
                emptyText.visibility = if (threads.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun open(threadId: Long, address: String) {
        startActivity(Intent(this, ConversationActivity::class.java)
            .putExtra(ConversationActivity.EXTRA_ADDRESS, address)
            .putExtra(ConversationActivity.EXTRA_PRIVATE_MODE, true))
    }

    /** Ongeza namba kwenye Private (hata kama bado hamjatumiana ujumbe). */
    private fun addNumberDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.hint_number)
            inputType = InputType.TYPE_CLASS_PHONE
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.private_add_title)
            .setMessage(R.string.private_add_body)
            .setView(input)
            .setPositiveButton(R.string.continue_) { _, _ ->
                val number = input.text.toString().trim()
                if (number.isNotEmpty()) {
                    Prefs.addPrivate(this, number)
                    open(-1L, number)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun options(t: Conversation) {
        val single = !t.address.contains(",")
        val blocked = single && Prefs.isBlocked(this, t.address)
        val items = mutableListOf(getString(R.string.select), getString(R.string.remove_from_private))
        if (single) items.add(getString(if (blocked) R.string.unblock_number else R.string.block_number))
        items.add(getString(R.string.delete_conversation))
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    getString(R.string.select) -> adapter.startSelection(t)
                    getString(R.string.remove_from_private) -> {
                        if (!SmsRepository.isDefaultSmsApp(this)) {
                            Toast.makeText(this, R.string.need_default, Toast.LENGTH_LONG).show()
                        } else io.execute {
                            // Ujumbe wa Private wa namba hii unarudi kuwa wa kawaida
                            val all = PrivateStore.makeNormal(this, t.address)
                            main.post {
                                Toast.makeText(this, if (all) R.string.removed_from_private else R.string.removed_partly, if (all) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                                load()
                            }
                        }
                    }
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

    // ---------- Kuchagua kwa mkupuo ----------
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
                R.id.cab_delete -> { confirmBulkDelete(); true }
                else -> false
            }
        override fun onDestroyActionMode(mode: androidx.appcompat.view.ActionMode) {
            cab = null
            if (adapter.selectMode) adapter.clearSelection()
        }
    }

    private fun confirmBulkDelete() {
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) return
        val addrs = sel.map { it.address }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_selected_title, sel.size))
            .setMessage(R.string.delete_selected_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                cab?.finish()
                io.execute { addrs.forEach { PrivateStore.deleteNumber(this, it) }; main.post { load() } }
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

    private fun confirmDelete(t: Conversation) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, t.name))
            .setMessage(R.string.delete_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                io.execute { PrivateStore.deleteNumber(this, t.address); main.post { load() } }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
