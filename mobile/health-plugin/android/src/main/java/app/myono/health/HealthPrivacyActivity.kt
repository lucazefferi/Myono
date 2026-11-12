package app.myono.health

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject

/** The exported rationale activity accepts no URL or data from its caller. */
class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val config = assets.open("capacitor.config.json").bufferedReader().use { JSONObject(it.readText()) }
            val origin = config.getJSONObject("plugins").getJSONObject("MyonoHealth").getString("origin")
            val uri = Uri.parse(origin)
            if (uri.scheme == "https" && uri.host != null && uri.userInfo == null) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$origin/privacy-policy")))
            }
        } catch (_: Exception) { /* No credentials or health data are logged on an unavailable browser. */ }
        finish()
    }
}
