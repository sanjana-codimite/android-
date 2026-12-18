package com.crispstatus.app.ui.cloud

import android.content.Context
import com.crispstatus.app.AppContainer
import com.crispstatus.app.cloud.CloudLinks
import com.crispstatus.app.ui.common.openLink
import kotlinx.coroutines.launch

/**
 * Opens the chat with the Status number. With [activate], "Start" is typed in (sending it opens the
 * 24-hour window) and the time is saved for the "Window open until" estimate.
 * [number] is the saved Status number unless given. Returns false when there's no number or nothing
 * can open wa.me links.
 */
fun Context.openCloudChat(
    container: AppContainer,
    activate: Boolean,
    number: String = container.cloud.settings.value.businessNumber,
): Boolean {
    if (number.isEmpty()) return false
    val opened = openLink(if (activate) CloudLinks.activate(number) else CloudLinks.chat(number))
    // App scope: the screen may go away while WhatsApp is open.
    if (opened && activate) container.appScope.launch { container.cloud.markActivated(System.currentTimeMillis()) }
    return opened
}
