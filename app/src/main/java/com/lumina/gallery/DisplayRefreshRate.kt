package com.lumina.gallery

import android.view.Display
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

internal fun Window.preferLuminaRefreshRate(display: Display?) {
    val preferredRate = display?.let {
        val activeMode = it.mode
        it.supportedModes.asSequence()
            .filter { mode -> mode.physicalWidth == activeMode.physicalWidth && mode.physicalHeight == activeMode.physicalHeight }
            .map { mode -> mode.refreshRate }
            .filter { rate -> rate in 89f..120.5f }
            .maxOrNull()
    } ?: 0f
    val params = attributes
    if (params.preferredRefreshRate != preferredRate) {
        params.preferredRefreshRate = preferredRate
        attributes = params
    }
}

@Composable
internal fun PreferLuminaDialogRefreshRate() {
    val view = LocalView.current
    val dialogWindow = (view.parent as? DialogWindowProvider)?.window ?: return
    SideEffect { dialogWindow.preferLuminaRefreshRate(view.display) }
}
