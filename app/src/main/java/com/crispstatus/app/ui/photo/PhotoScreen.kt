package com.crispstatus.app.ui.photo

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.appContainer
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.media.BitmapLoader
import com.crispstatus.app.media.PhotoMode
import com.crispstatus.app.ui.common.ChoiceRow
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun PhotoScreen(onBack: () -> Unit, onStarted: () -> Unit) {
    val container = appContainer()
    val vm = viewModel { PhotoViewModel(container) }
    val ui by vm.ui.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris -> vm.setPhotos(uris) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    LaunchedEffect(Unit) { vm.setPhotos(container.inbox.takePhotos()) }

    ScreenScaffold(title = "Photo", onBack = onBack) {
        if (ui.uris.isEmpty()) {
            Text(
                "Pick one or more photos. Each one is prepared on its own, so you can post them as separate statuses.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text("Pick photos") }
        } else {
            Text(
                "${ui.uris.size} photo${if (ui.uris.size > 1) "s" else ""}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ui.uris) { Thumbnail(it) }
            }
            TextButton(onClick = pick) { Text("Pick different photos") }

            SectionTitle("Share as")
            ChoiceRow(
                options = listOf(PhotoMode.IMAGE to "Photo", PhotoMode.VIDEO to "Still video"),
                selected = ui.mode,
                onSelect = vm::setMode,
            )
            Spacer(Modifier.height(8.dp))
            when (ui.mode) {
                PhotoMode.IMAGE -> Text(
                    "A clean JPEG, long side up to ${StatusSpec.PHOTO_LONG_SIDE_PX} px. " +
                        "Location data is removed.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                PhotoMode.VIDEO -> {
                    Text(
                        "A short ${StatusSpec.PHOTO_AS_VIDEO_WIDTH}×${StatusSpec.PHOTO_AS_VIDEO_HEIGHT} clip with no sound. " +
                            "A still video usually stays sharper on Status than a photo.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SectionTitle("Length: ${ui.videoSeconds} s")
                    SecondsSlider(ui.videoSeconds, vm::setVideoSeconds)
                    SectionTitle("Frame")
                    ChoiceRow(
                        options = listOf(false to "Fit (black bars)", true to "Fill (crop)"),
                        selected = ui.fill,
                        onSelect = vm::setFill,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { if (vm.optimize()) onStarted() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Optimize") }
        }
    }
}

// The value-based Slider is deprecated in Material 3 1.5 in favour of SliderState, but it still
// works and keeps the length in the ViewModel as the single source of truth.
@Suppress("DEPRECATION")
@Composable
private fun SecondsSlider(seconds: Int, onChange: (Int) -> Unit) {
    val min = StatusSpec.PHOTO_AS_VIDEO_MIN_SECONDS
    val max = StatusSpec.PHOTO_AS_VIDEO_MAX_SECONDS
    Slider(
        value = seconds.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = min.toFloat()..max.toFloat(),
        steps = max - min - 1,
    )
}

private const val THUMBNAIL_PX = 240

@Composable
private fun Thumbnail(uri: Uri) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                BitmapLoader.decode(context, uri) { w, h -> THUMBNAIL_PX.toDouble() / max(w, h) }
            } catch (_: Exception) {
                null // The job reports unreadable photos properly; a missing thumbnail is enough here.
            }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(88.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(88.dp))
        }
    }
}
