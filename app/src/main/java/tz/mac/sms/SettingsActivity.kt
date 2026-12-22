package tz.mac.sms

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

/** Mipangilio ya SMS: ujumbe, maandishi, mwonekano, arifa, Private na mengineyo. */
class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.settings)
        Look.styleBars(this)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settingsContainer, SettingsFragment())
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    class SettingsFragment : PreferenceFragmentCompat() {

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            preferenceManager.sharedPreferencesName = Prefs.FILE_NAME
            setPreferencesFromResource(R.xml.settings, rootKey)
            val ctx = requireContext()

            // ---------- Ujumbe ----------
            findPreference<Preference>("relay")?.setOnPreferenceClickListener {
                startActivity(Intent(ctx, RelayActivity::class.java)); true
            }
            findPreference<Preference>("default_app")?.setOnPreferenceClickListener {
                requestDefaultApp(); true
            }
            findPreference<Preference>("blocked_numbers")?.let { p ->
                fun refresh() { p.summary = getString(R.string.blocked_numbers_summary, Prefs.blockedNumbers(ctx).size) }
                refresh()
                p.setOnPreferenceClickListener { showBlockedNumbers { refresh() }; true }
            }

            findPreference<ListPreference>(Prefs.KEY_SIM)?.let { p ->
                val sims = SimHelper.activeSims(ctx)
                if (sims.size < 2) {
                    p.isEnabled = false
                    p.summary = getString(R.string.sim_only_one)
                } else {
                    p.entries = sims.map { it.label }.toTypedArray()
                    p.entryValues = sims.map { it.subId.toString() }.toTypedArray()
                    if (p.value == null || sims.none { it.subId.toString() == p.value }) {
                        p.value = sims.first().subId.toString()
                    }
                    p.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                }
            }

            // ---------- Mapambo ----------
            mapOf(
                "cz_themes" to CustomizeActivity.THEMES, "cz_wallpaper" to CustomizeActivity.WALLPAPER,
                "cz_fonts" to CustomizeActivity.FONTS, "cz_colors" to CustomizeActivity.COLORS,
                "cz_bubbles" to CustomizeActivity.BUBBLES, "cz_avatars" to CustomizeActivity.AVATARS
            ).forEach { (key, mode) ->
                findPreference<Preference>(key)?.setOnPreferenceClickListener {
                    CustomizeActivity.open(ctx, mode); true
                }
            }

            // ---------- Arifa ----------
            findPreference<Preference>("notif_sound")?.setOnPreferenceClickListener {
                openChannelSettings(Notifier.CHANNEL_ID); true
            }
            findPreference<Preference>("private_notif_sound")?.setOnPreferenceClickListener {
                openChannelSettings(Notifier.CHANNEL_PRIVATE); true
            }
            findPreference<Preference>("test_private_notif")?.setOnPreferenceClickListener {
                testPrivateNotification(); true
            }

            // ---------- Private ----------
            findPreference<androidx.preference.SwitchPreferenceCompat>(Prefs.KEY_PRIVATE_BIOMETRIC)?.let { p ->
                if (!Biometric.available(ctx)) {
                    p.isEnabled = false
                    p.summary = getString(R.string.pref_biometric_none)
                }
            }
            findPreference<ListPreference>(Prefs.KEY_PRIVATE_TIMEOUT)?.setOnPreferenceChangeListener { _, v ->
                PrivateLock.timeoutMs = ((v as String).toLongOrNull() ?: 120L) * 1000L; true
            }
            findPreference<Preference>("change_password")?.setOnPreferenceClickListener {
                startActivity(Intent(ctx, LockActivity::class.java)
                    .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CHANGE_PASSWORD))
                true
            }

            // ---------- Ujumbe unaojirudia ----------
            findPreference<Preference>("dedupe_clean")?.setOnPreferenceClickListener {
                cleanDuplicates(); true
            }

            // ---------- Lugha ----------
            findPreference<ListPreference>(Lang.KEY)?.setOnPreferenceChangeListener { _, v ->
                Lang.set(ctx, v as String); true
            }

            // ---------- Mengineyo ----------
            findPreference<Preference>("install")?.setOnPreferenceClickListener {
                InstallHelper.showDialog(requireActivity()); true
            }
            findPreference<Preference>("version")?.summary = try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            } catch (_: Exception) { "" }
        }

        override fun onResume() {
            super.onResume()
            findPreference<Preference>("default_app")?.summary = getString(
                if (SmsRepository.isDefaultSmsApp(requireContext())) R.string.default_app_yes
                else R.string.default_app_no
            )
            findPreference<Preference>("dedupe_clean")?.summary =
                getString(R.string.pref_dedupe_clean_summary, Prefs.dedupeBlocked(requireContext()))
            findPreference<Preference>("change_password")?.title = getString(
                if (Prefs.hasPassword(requireContext())) R.string.change_password else R.string.create_password
            )
        }

        /** Orodha ya namba zilizozuiwa; bonyeza moja kuiondoa. */
        private fun showBlockedNumbers(onChange: () -> Unit) {
            val ctx = requireContext()
            val nums = Prefs.blockedNumbers(ctx).sorted()
            if (nums.isEmpty()) {
                Toast.makeText(ctx, R.string.no_blocked, Toast.LENGTH_SHORT).show(); return
            }
            androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setTitle(R.string.blocked_numbers)
                .setItems(nums.toTypedArray()) { _, which ->
                    val n = nums[which]
                    androidx.appcompat.app.AlertDialog.Builder(ctx)
                        .setMessage(getString(R.string.unblock_q, n))
                        .setPositiveButton(R.string.unblock_number) { _, _ ->
                            Prefs.removeBlocked(ctx, n)
                            Toast.makeText(ctx, getString(R.string.unblocked_toast, n), Toast.LENGTH_SHORT).show()
                            onChange()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }

        /** Hutafuta nakala zilizopo, huonyesha idadi, kisha hufuta ukikubali. */
        private fun cleanDuplicates() {
            val ctx = requireContext()
            if (!SmsRepository.isDefaultSmsApp(ctx)) {
                Toast.makeText(ctx, R.string.need_default, Toast.LENGTH_LONG).show(); return
            }
            val window = Prefs.dedupeWindowMs(ctx).takeIf { it > 0 } ?: 86_400_000L
            Toast.makeText(ctx, R.string.dedupe_searching, Toast.LENGTH_SHORT).show()
            Thread {
                val ids = try { SmsRepository.findDuplicates(ctx, window) } catch (_: Exception) { emptyList() }
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    if (ids.isEmpty()) {
                        Toast.makeText(ctx, R.string.dedupe_none, Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    androidx.appcompat.app.AlertDialog.Builder(ctx)
                        .setTitle(getString(R.string.dedupe_found, ids.size))
                        .setMessage(R.string.dedupe_found_body)
                        .setPositiveButton(R.string.delete) { _, _ ->
                            Thread {
                                val n = SmsRepository.deleteMessages(ctx, ids)
                                activity?.runOnUiThread {
                                    Toast.makeText(ctx, getString(R.string.dedupe_deleted, n), Toast.LENGTH_LONG).show()
                                }
                            }.start()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }.start()
        }

        private fun requestDefaultApp() {
            val ctx = requireContext()
            if (SmsRepository.isDefaultSmsApp(ctx)) {
                Toast.makeText(ctx, R.string.default_app_yes, Toast.LENGTH_SHORT).show()
                return
            }
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_SMS)
            } else {
                Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                    .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, ctx.packageName)
            }
            try { startActivity(intent) } catch (_: Exception) { }
        }

        /** Sauti, mtetemo na mwanga wa arifa vinadhibitiwa na Android yenyewe. */
        private fun openChannelSettings(channel: String) {
            val ctx = requireContext()
            Notifier.createChannels(ctx)
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:" + ctx.packageName))
            }
            try { startActivity(intent) } catch (_: Exception) { }
        }

        /** Huonyesha mfano wa arifa ya Private ili uone itakavyoonekana. */
        @android.annotation.SuppressLint("MissingPermission")
        private fun testPrivateNotification() {
            val ctx = requireContext()
            Notifier.createChannels(ctx)
            val n = androidx.core.app.NotificationCompat.Builder(ctx, Notifier.CHANNEL_PRIVATE)
                .setSmallIcon(Notifier.privateIconRes(Prefs.privateIcon(ctx)))
                .setContentTitle(Prefs.privateTitle(ctx))
                .setAutoCancel(true)
                .build()
            try {
                androidx.core.app.NotificationManagerCompat.from(ctx).notify(999_001, n)
            } catch (_: SecurityException) {
                Toast.makeText(ctx, R.string.notif_permission_needed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
