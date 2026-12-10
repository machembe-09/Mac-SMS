package tz.mac.sms

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

/** Kutafuta ujumbe kwa neno, namba au jina. */
class SearchActivity : AppCompatActivity() {

    private lateinit var input: EditText
    private lateinit var emptyText: TextView
    private val adapter = SearchAdapter { r ->
        startActivity(Intent(this, ConversationActivity::class.java)
            .putExtra(ConversationActivity.EXTRA_THREAD_ID, r.threadId)
            .putExtra(ConversationActivity.EXTRA_ADDRESS, r.address))
    }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.search)
        Look.styleBars(this)
        findViewById<View>(android.R.id.content).background = Look.background(this, chat = false)

        input = findViewById(R.id.searchInput)
        emptyText = findViewById(R.id.emptyText)
        val list = findViewById<RecyclerView>(R.id.results)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                // Subiri kidogo mtumiaji amalize kuandika
                pending?.let { main.removeCallbacks(it) }
                pending = Runnable { search(s?.toString() ?: "") }.also { main.postDelayed(it, 250) }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        input.requestFocus()
        input.post {
            getSystemService(InputMethodManager::class.java)?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun search(q: String) {
        val gen = ++generation
        if (q.isBlank()) {
            adapter.submit(emptyList(), "")
            emptyText.visibility = View.GONE
            return
        }
        io.execute {
            val results = try { SmsRepository.search(this, q) } catch (_: SecurityException) { emptyList() }
            main.post {
                if (gen != generation) return@post // matokeo ya zamani
                adapter.submit(results, q.trim())
                emptyText.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }
}
