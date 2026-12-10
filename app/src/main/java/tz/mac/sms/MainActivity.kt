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
import androidx.appcompat.app.AppCompatDelegate
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var list: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var defaultBanner: View
    private val adapter = ThreadAdapter(
        onClick = { openConversation(it.threadId, it.address) },
        onLongClick = { threadOptions(it) }
    )
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = load()
    }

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

        findViewById<Button>(R.id.makeDefaultButton).setOnClickListener { requestDefaultApp() }
        findViewById<FloatingActionButton>(R.id.newMessageFab).setOnClickListener { newMessageDialog() }

        askPermissions()
    }

    override fun onResume() {
        super.onResume()
        PrivateLock.lock() // ukirudi skrini kuu, Private inajifunga
        updateBanner()
        contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        load()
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
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> startActivity(Intent(this, SearchActivity::class.java))
            R.id.action_private -> startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_PRIVATE_LIST))
            R.id.action_theme -> themeDialog()
            R.id.action_sim -> simDialog()
            R.id.action_install -> InstallHelper.showDialog(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun themeDialog() {
        val modes = intArrayOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES
        )
        val labels = arrayOf(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark))
        val current = modes.indexOf(Prefs.themeMode(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.theme_title)
            .setSingleChoiceItems(labels, current) { d, which ->
                d.dismiss()
                Prefs.setThemeMode(this, modes[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun simDialog() {
        val sims = SimHelper.activeSims(this)
        if (sims.size < 2) {
            Toast.makeText(this, R.string.sim_only_one, Toast.LENGTH_LONG).show()
            return
        }
        val current = sims.indexOf(SimHelper.preferredSim(this, sims)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.sim_title)
            .setSingleChoiceItems(sims.map { it.label }.toTypedArray(), current) { d, which ->
                Prefs.setDefaultSim(this, sims[which].subId)
                d.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
        permissionLauncher.launch(perms.toTypedArray())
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

    // ---------- Orodha ----------
    private fun load() {
        io.execute {
            val threads = try {
                SmsRepository.getThreads(this, Filter.NORMAL)
            } catch (_: SecurityException) { emptyList() }
            main.post {
                adapter.submit(threads)
                emptyText.visibility = if (threads.isEmpty()) View.VISIBLE else View.GONE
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
        val options = arrayOf(getString(R.string.move_to_private), getString(R.string.delete_conversation))
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> moveToPrivate(t.address)
                    1 -> confirmDelete(t)
                }
            }
            .show()
    }

    private fun moveToPrivate(address: String) {
        if (!Prefs.hasPassword(this)) {
            // Mara ya kwanza: weka nenosiri kwanza, kisha namba inahamishwa
            startActivity(Intent(this, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_PRIVATE_LIST)
                .putExtra(LockActivity.EXTRA_ADD_PRIVATE, address))
            return
        }
        Prefs.addPrivate(this, address)
        Toast.makeText(this, R.string.moved_to_private, Toast.LENGTH_SHORT).show()
        load()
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
                io.execute { SmsRepository.deleteThread(this, t.threadId); main.post { load() } }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
