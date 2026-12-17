package com.crispstatus.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.crispstatus.app.media.MediaProbe

/** The app's long-lived services, created once in [CrispApplication]. */
class AppContainer(val app: Application) {
    val probe = MediaProbe(app)
}

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as CrispApplication).container
