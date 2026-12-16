package com.officialdev.queueease

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.officialdev.queueease.notify.Notifier
import com.officialdev.queueease.ui.QueueEaseApp
import com.officialdev.queueease.ui.theme.QueueEaseTheme

/*
 * MainActivity.kt - the one Android "screen holder". Everything you see is
 * drawn by Compose inside it (see ui/QueueEaseApp.kt).
 */
class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()                 // draw behind the status bar; Page() adds the right padding
        Notifier.createChannels(this)      // set up the alert channels once
        setContent { QueueEaseTheme { QueueEaseApp(vm) } }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshQuietly()                // coming back to the app: get fresh news straight away
    }
}
