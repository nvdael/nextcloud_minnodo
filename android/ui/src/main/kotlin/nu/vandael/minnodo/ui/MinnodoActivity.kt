package nu.vandael.minnodo.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.ui.theme.MinnodoTheme

/** The activity that starts the app. Every screen is a composable inside it. */
class MinnodoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val minnodo = Minnodo.get(this)
        setContent {
            MinnodoTheme {
                MinnodoApp(minnodo)
            }
        }
    }
}
