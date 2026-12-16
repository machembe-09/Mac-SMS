package tz.mac.sms

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Arifa ya ujumbe wa Private ikiguswa: haifungui chochote.
 * Arifa inaondoka na simu inarudi kwenye skrini kuu (home), bila kuonyesha Mac - SMS.
 */
class DismissActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
