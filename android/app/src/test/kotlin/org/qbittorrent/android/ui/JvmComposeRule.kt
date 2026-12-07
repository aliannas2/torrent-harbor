// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

internal fun createJvmComposeRule() = createAndroidComposeRule<ComponentActivity>().also {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val component = ComponentName(app, ComponentActivity::class.java)
    if (app.packageManager.resolveActivity(Intent().setComponent(component), 0) == null) {
        // The release manifest excludes the debug-only Compose host. Register it in Robolectric.
        shadowOf(app.packageManager).addOrUpdateActivity(ActivityInfo().apply {
            name = component.className
            packageName = component.packageName
            applicationInfo = app.applicationInfo
            theme = android.R.style.Theme_Material_Light_NoActionBar
            flags = ActivityInfo.FLAG_HARDWARE_ACCELERATED
            enabled = true
            exported = true
        })
    }
}
