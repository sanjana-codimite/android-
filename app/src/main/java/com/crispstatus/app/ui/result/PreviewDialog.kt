package com.crispstatus.app.ui.result

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.ui.common.VideoPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plays a finished video or shows a finished photo, inside the app. */
@Composable
fun PreviewDialog(item: OutputItem, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Black,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f),
        ) {
            Column {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.mimeType.startsWith("video/")) {
                        VideoPreview(Uri.fromFile(item.file), Modifier.fillMaxSize(), autoPlay = true)
                    } else {
                        PhotoView(item)
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Close", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun PhotoView(item: OutputItem) {
    val bitmap by produceState<Bitmap?>(null, item.file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(item.file.absolutePath) }
    }
    val loaded = bitmap
    if (loaded == null) {
        CircularProgressIndicator()
    } else {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = item.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
