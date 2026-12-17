package com.crispstatus.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.crispstatus.app.ui.theme.CrispTheme

class MainActivity : ComponentActivity() {
    private val inbox get() = (application as CrispApplication).container.inbox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only a fresh launch carries a new share; a recreated activity already handled it.
        if (savedInstanceState == null) inbox.receive(intent, contentResolver)
        enableEdgeToEdge()
        setContent {
            CrispTheme {
                CrispApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        inbox.receive(intent, contentResolver)
    }
}
