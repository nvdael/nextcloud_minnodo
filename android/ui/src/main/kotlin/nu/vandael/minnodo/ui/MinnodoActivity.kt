package nu.vandael.minnodo.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.MutableStateFlow
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.ui.background.Background
import nu.vandael.minnodo.ui.quickadd.Shortcuts
import nu.vandael.minnodo.ui.theme.MinnodoTheme

/**
 * The activity that starts the app. Every screen is a composable inside it. A notification, the
 * widget or a shortcut opens it at a [Destination], which the main screen opens.
 */
class MinnodoActivity : ComponentActivity() {
    private val destination = MutableStateFlow<Destination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val minnodo = Minnodo.get(this)
        Background.start(this)
        Shortcuts.publish(this)
        // Not again when the activity is made anew, as after turning the phone.
        if (savedInstanceState == null) destination.value = Destination.of(intent)
        setContent {
            MinnodoTheme(minnodo) {
                MinnodoApp(minnodo, destination)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Destination.of(intent)?.let { destination.value = it }
    }
}
