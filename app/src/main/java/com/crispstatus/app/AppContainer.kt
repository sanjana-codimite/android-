package com.crispstatus.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.crispstatus.app.cloud.CloudHttp
import com.crispstatus.app.cloud.CloudSender
import com.crispstatus.app.cloud.CloudSettingsRepo
import com.crispstatus.app.cloud.WhatsAppCloudClient
import com.crispstatus.app.data.LabStore
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.data.SettingsRepo
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.job.JobRunner
import com.crispstatus.app.media.LadderExporter
import com.crispstatus.app.media.MediaProbe
import com.crispstatus.app.media.PhotoOptimizer
import com.crispstatus.app.media.PhotoToVideo
import com.crispstatus.app.media.TransformerRunner
import com.crispstatus.app.media.VideoOptimizer
import com.crispstatus.app.share.ShareInbox
import com.crispstatus.app.share.WhatsAppSharer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The app's long-lived services, created once in [CrispApplication]. */
class AppContainer(val app: Application) {
    /** Lives as long as the process; used for jobs that must survive screen changes. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = SettingsRepo(app, appScope)
    val cloud = CloudSettingsRepo(app, appScope)

    /** Settings overrides applied; parts capped at the Cloud API's 16 MB once Cloud delivery is set up. */
    val limits: StateFlow<Limits> = combine(settings.limits, cloud.ready) { limits, cloudReady ->
        if (cloudReady) limits.cappedForCloud() else limits
    }.stateIn(appScope, SharingStarted.Eagerly, settings.limits.value)

    val inbox = ShareInbox()
    val probe = MediaProbe(app)
    val store = OutputStore(app)
    val sharer = WhatsAppSharer(app, store)
    private val runner = TransformerRunner(app)
    val lab = LabStore(app, appScope)
    val jobs = JobRunner(
        appContext = app,
        scope = appScope,
        store = store,
        videoOptimizer = VideoOptimizer(runner, probe, store),
        photoOptimizer = PhotoOptimizer(app),
        photoToVideo = PhotoToVideo(app, runner, probe, store),
        ladderExporter = LadderExporter(runner, probe, store),
        labStore = lab,
    )
    val cloudSender = CloudSender(app, appScope, cloud) { WhatsAppCloudClient(CloudHttp.newClient()) }
}

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as CrispApplication).container
