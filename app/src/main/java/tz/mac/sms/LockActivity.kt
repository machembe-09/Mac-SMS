package tz.mac.sms

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/** Kama simu ina alama ya kidole au sura iliyosajiliwa, na mtumiaji ameiruhusu. */
object Biometric {
    // WEAK inajumuisha sura (face unlock) kwenye simu nyingi; STRONG ni alama ya kidole
    const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun available(c: android.content.Context): Boolean =
        BiometricManager.from(c).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun canUse(c: android.content.Context): Boolean =
        Prefs.hasPassword(c) && Prefs.privateBiometric(c) && available(c)
}

/**
 * Skrini ya nenosiri la Private.
 * - Mara ya kwanza: unaweka nenosiri jipya (mara mbili).
 * - Baadaye: unaingiza nenosiri ili kufungua Private au mazungumzo ya siri.
 */
class LockActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TARGET = "target"
        const val EXTRA_ADD_PRIVATE = "add_private"
        const val TARGET_PRIVATE_LIST = 1
        const val TARGET_CONVERSATION = 2
        const val TARGET_CHANGE_PASSWORD = 3
        private const val MIN_LENGTH = 4
    }

    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var pass1: EditText
    private lateinit var pass2: EditText
    private lateinit var error: TextView
    private lateinit var forgot: TextView
    private var settingUp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent.getIntExtra(EXTRA_TARGET, TARGET_PRIVATE_LIST)

        // Kama Private tayari iko wazi, nenda moja kwa moja
        if (target != TARGET_CHANGE_PASSWORD && Prefs.hasPassword(this) && PrivateLock.isUnlocked()) {
            proceed(); return
        }

        setContentView(R.layout.activity_lock)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.private_title)
        Look.styleBars(this)

        titleView = findViewById(R.id.lockTitle)
        subtitleView = findViewById(R.id.lockSubtitle)
        pass1 = findViewById(R.id.pass1)
        pass2 = findViewById(R.id.pass2)
        error = findViewById(R.id.lockError)
        forgot = findViewById(R.id.forgotPassword)
        val button = findViewById<Button>(R.id.lockButton)

        // Kubadilisha nenosiri kunahitaji nenosiri la sasa kwanza (kama Private imefungwa)
        settingUp = !Prefs.hasPassword(this) ||
            (target == TARGET_CHANGE_PASSWORD && PrivateLock.isUnlocked())
        if (settingUp) {
            titleView.setText(if (target == TARGET_CHANGE_PASSWORD) R.string.change_password else R.string.create_password)
            subtitleView.setText(R.string.create_password_hint)
            pass2.visibility = View.VISIBLE
            forgot.visibility = View.GONE
            button.setText(R.string.save)
        } else {
            titleView.setText(R.string.enter_password)
            subtitleView.setText(R.string.enter_password_hint)
            pass2.visibility = View.GONE
            forgot.visibility = View.VISIBLE
            button.setText(R.string.open)
        }

        button.setOnClickListener { submit() }

        // Alama ya kidole / sura: kwa kufungua tu (si kwa kuweka au kubadilisha nenosiri)
        val bioButton = findViewById<Button>(R.id.biometricButton)
        if (!settingUp && target != TARGET_CHANGE_PASSWORD && Biometric.canUse(this)) {
            bioButton.visibility = View.VISIBLE
            bioButton.setOnClickListener { showBiometric() }
            if (savedInstanceState == null) pass1.post { showBiometric() } // fungua papo hapo
        }
        val last = if (settingUp) pass2 else pass1
        last.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) { submit(); true } else false
        }
        forgot.setOnClickListener { forgotDialog() }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun showBiometric() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    PrivateLock.unlock()
                    proceed()
                }
                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    // Ukibonyeza "Tumia nenosiri" au kughairi: andika nenosiri badala yake
                    if (code != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        code != BiometricPrompt.ERROR_USER_CANCELED &&
                        code != BiometricPrompt.ERROR_CANCELED
                    ) showError(msg.toString())
                    pass1.requestFocus()
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.biometric_title))
            .setSubtitle(getString(R.string.biometric_subtitle))
            .setNegativeButtonText(getString(R.string.use_password))
            .setAllowedAuthenticators(Biometric.AUTHENTICATORS)
            .build()
        try { prompt.authenticate(info) } catch (_: Exception) { }
    }

    private fun submit() {
        error.visibility = View.GONE
        val p1 = pass1.text.toString()

        if (settingUp) {
            val p2 = pass2.text.toString()
            when {
                p1.length < MIN_LENGTH -> showError(getString(R.string.password_too_short, MIN_LENGTH))
                p1 != p2 -> showError(getString(R.string.password_mismatch))
                else -> {
                    Prefs.setPassword(this, p1)
                    PrivateLock.unlock()
                    if (intent.getIntExtra(EXTRA_TARGET, 0) == TARGET_CHANGE_PASSWORD) {
                        android.widget.Toast.makeText(this, R.string.password_changed, android.widget.Toast.LENGTH_SHORT).show()
                        finish()
                    } else proceed()
                }
            }
            return
        }

        val wait = Prefs.waitSeconds(this)
        if (wait > 0) { showError(getString(R.string.wait_seconds, wait)); return }
        if (Prefs.checkPassword(this, p1)) {
            PrivateLock.unlock()
            proceed()
        } else {
            pass1.setText("")
            val w = Prefs.waitSeconds(this)
            showError(if (w > 0) getString(R.string.wait_seconds, w) else getString(R.string.wrong_password))
        }
    }

    private fun showError(msg: String) {
        error.text = msg
        error.visibility = View.VISIBLE
    }

    /** Hufungua kile kilichoombwa baada ya nenosiri sahihi. */
    private fun proceed() {
        intent.getStringExtra(EXTRA_ADD_PRIVATE)?.let { a ->
            Prefs.addPrivate(this, a)
            Thread { PrivateStore.moveToPrivate(applicationContext, a) }.start()
        }
        when (intent.getIntExtra(EXTRA_TARGET, TARGET_PRIVATE_LIST)) {
            // Nenosiri la sasa limethibitishwa: sasa weka jipya
            TARGET_CHANGE_PASSWORD -> startActivity(
                Intent(this, LockActivity::class.java).putExtra(EXTRA_TARGET, TARGET_CHANGE_PASSWORD)
            )
            TARGET_CONVERSATION -> startActivity(
                Intent(this, ConversationActivity::class.java)
                    .putExtra(ConversationActivity.EXTRA_THREAD_ID,
                        intent.getLongExtra(ConversationActivity.EXTRA_THREAD_ID, -1L))
                    .putExtra(ConversationActivity.EXTRA_ADDRESS,
                        intent.getStringExtra(ConversationActivity.EXTRA_ADDRESS))
            )
            else -> startActivity(Intent(this, PrivateActivity::class.java))
        }
        finish()
    }

    /** Ukisahau nenosiri: ujumbe wote wa Private unafutwa ili usionekane na mtu mwingine. */
    private fun forgotDialog() {
        if (!SmsRepository.isDefaultSmsApp(this)) {
            // Bila kuwa app ya msingi hatuwezi kufuta, na ujumbe ungeonekana wazi
            android.widget.Toast.makeText(this, R.string.need_default, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.forgot_title)
            .setMessage(R.string.forgot_body)
            .setPositiveButton(R.string.forgot_confirm) { _, _ ->
                Thread {
                    try {
                        PrivateStore.clearAll(this)
                        if (!PrivateStore.migrated(this)) SmsRepository.getThreads(this, Filter.PRIVATE).forEach {
                            SmsRepository.deleteThread(this, it.threadId)
                        }
                    } catch (_: Exception) { }
                    Prefs.clearPrivate(this)
                    runOnUiThread { recreate() }
                }.start()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
