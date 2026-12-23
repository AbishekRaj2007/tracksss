package app.tracksss.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Route each side-button launch through the same app lock and voice flow as the notification. */
class VoiceSplitActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(
                Intent("app.tracksss.VOICE_SPLIT")
                    .setClassName("app.tracksss", "app.tracksss.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, R.string.missing, Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
