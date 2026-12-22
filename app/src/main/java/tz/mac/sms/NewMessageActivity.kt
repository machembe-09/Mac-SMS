package tz.mac.sms

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.concurrent.Executors

/** Mtu mmoja (au namba moja ya mtu) kwenye orodha ya Contacts. */
data class ContactEntry(val name: String, val number: String, val label: String)

/**
 * Ujumbe mpya: tafuta mtu kwa JINA (kibodi ya herufi) au badilisha kuwa kibodi ya namba.
 * EXTRA_FOR_PRIVATE = true: namba unayochagua inaongezwa kwenye Private.
 */
class NewMessageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FOR_PRIVATE = "for_private"
    }

    private lateinit var input: EditText
    private lateinit var toggle: MaterialButton
    private lateinit var emptyText: TextView
    private val adapter = ContactAdapter()
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var all: List<ContactEntry> = emptyList()
    private var numberMode = false
    private val forPrivate get() = intent.getBooleanExtra(EXTRA_FOR_PRIVATE, false)

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) { SmsRepository.clearNameCache(); loadContacts() } else filter()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_new_message)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(if (forPrivate) R.string.private_add_title else R.string.new_message)
        Look.styleBars(this)
        findViewById<View>(android.R.id.content).background = Look.background(this, chat = false)

        input = findViewById(R.id.searchInput)
        toggle = findViewById(R.id.keyboardToggle)
        emptyText = findViewById(R.id.emptyText)
        val list = findViewById<RecyclerView>(R.id.contactList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.setHasFixedSize(true)

        val p = Look.palette(this)
        emptyText.setTextColor(p.summary)
        input.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 24 * resources.displayMetrics.density; setColor(p.inputBg)
        }
        input.setTextColor(p.inputText)
        input.setHintTextColor(Look.alpha(p.inputText, 0x90))
        Style.apply(input, 16f)

        setKeyboard(numbers = false)
        toggle.setOnClickListener { setKeyboard(!numberMode) }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = filter()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                val q = input.text.toString().trim()
                if (looksLikeNumber(q)) open(q) else adapter.first()?.let { open(it.number) }
                true
            } else false
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
            == PackageManager.PERMISSION_GRANTED
        ) loadContacts() else contactsPermission.launch(Manifest.permission.READ_CONTACTS)

        input.requestFocus()
        input.post { getSystemService(InputMethodManager::class.java)?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    /** Kibodi ya herufi (kutafuta kwa jina) au ya namba. */
    private fun setKeyboard(numbers: Boolean) {
        numberMode = numbers
        input.inputType = if (numbers) InputType.TYPE_CLASS_PHONE
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
        input.imeOptions = EditorInfo.IME_ACTION_GO
        input.setSelection(input.text.length)
        toggle.text = getString(if (numbers) R.string.keyboard_letters else R.string.keyboard_numbers)
        getSystemService(InputMethodManager::class.java)?.restartInput(input)
    }

    private fun loadContacts() {
        io.execute {
            val out = ArrayList<ContactEntry>()
            val seen = HashSet<String>()
            try {
                contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.LABEL
                    ),
                    null, null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE NOCASE ASC"
                )?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0) ?: continue
                        val num = c.getString(1) ?: continue
                        // namba ileile ya mtu yuleyule isijirudie
                        if (!seen.add(name + "|" + Prefs.normalize(num))) continue
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            resources, c.getInt(2), c.getString(3) ?: ""
                        ).toString()
                        out.add(ContactEntry(name, num, label))
                    }
                }
            } catch (_: Exception) { }
            main.post { all = out; filter() }
        }
    }

    private fun looksLikeNumber(q: String) =
        q.isNotEmpty() && q.count { it.isDigit() } >= 3 && q.all { it.isDigit() || it in "+ -()" }

    /** Huchuja kwa jina au namba kadri unavyoandika. */
    private fun filter() {
        val q = input.text.toString().trim()
        val digits = q.filter { it.isDigit() }
        val words = q.lowercase().split(" ").filter { it.isNotEmpty() }
        val result = if (q.isEmpty()) all else all.filter { c ->
            val n = c.name.lowercase()
            (words.isNotEmpty() && words.all { w -> n.split(" ").any { it.startsWith(w) } || n.contains(w) }) ||
                (digits.length >= 3 && c.number.filter { it.isDigit() }.contains(digits))
        }
        val rows = ArrayList<ContactEntry>()
        if (looksLikeNumber(q)) rows.add(ContactEntry(getString(R.string.send_to_number, q), q, ""))
        rows.addAll(result)
        adapter.submit(rows)
        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        emptyText.setText(
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) R.string.contacts_permission else R.string.no_contacts
        )
    }

    private fun open(number: String) {
        val address = number.trim()
        if (address.isEmpty()) return
        if (forPrivate) {
            // Kutoka ndani ya Private: ongeza namba na ufungue mazungumzo yake ya Private
            Prefs.addPrivate(this, address)
            val ctx = applicationContext
            Thread { PrivateStore.moveToPrivate(ctx, address) }.start()
        }
        // Vinginevyo (hata kama namba iko Private) yanafunguka mazungumzo ya KAWAIDA
        val fwd = intent.getStringExtra(Intent.EXTRA_TEXT)   // ujumbe unaosambazwa (forward)
        startActivity(Intent(this, ConversationActivity::class.java)
            .putExtra(ConversationActivity.EXTRA_THREAD_ID, -1L)
            .putExtra(ConversationActivity.EXTRA_ADDRESS, address)
            .putExtra(ConversationActivity.EXTRA_PRIVATE_MODE, forPrivate)
            .apply { if (!fwd.isNullOrEmpty()) putExtra("sms_body", fwd) })
        finish()
    }

    inner class ContactAdapter : RecyclerView.Adapter<RowVH>() {
        private var items: List<ContactEntry> = emptyList()

        fun submit(newItems: List<ContactEntry>) { items = newItems; notifyDataSetChanged() }
        fun first(): ContactEntry? = items.firstOrNull()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            RowVH(LayoutInflater.from(parent.context).inflate(R.layout.item_thread, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: RowVH, position: Int) {
            val c = items[position]
            val ctx = h.itemView.context
            val p = Look.palette(ctx)
            h.name.text = c.name
            h.snippet.text = if (c.label.isNotEmpty()) "${c.number} · ${c.label}" else c.number
            h.date.text = ""
            h.badge.visibility = View.GONE
            Style.apply(h.name, 16f); Style.apply(h.snippet, 14f); Style.apply(h.avatar, 18f, true)
            h.name.setTextColor(p.name); h.snippet.setTextColor(p.summary)
            val style = Look.avatarStyle(ctx)
            if (style == AvatarDrawable.HIDDEN) h.avatar.visibility = View.GONE else {
                h.avatar.visibility = View.VISIBLE
                val ac = Look.avatarColorFor(ctx, c.name)
                h.avatar.text = if (c.label.isEmpty()) "#" else (c.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#")
                h.avatar.background = AvatarDrawable(style, ac, ctx.resources.displayMetrics.density)
                h.avatar.setTextColor(if (style == 2) ac else p.avatarText)
            }
            h.itemView.setOnClickListener { open(c.number) }
        }
    }
}
