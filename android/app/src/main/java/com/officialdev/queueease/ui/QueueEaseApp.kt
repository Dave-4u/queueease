package com.officialdev.queueease.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.ui.admin.AdminScreen
import com.officialdev.queueease.ui.components.Banner
import com.officialdev.queueease.ui.customer.CustomerScreen
import com.officialdev.queueease.ui.display.DisplayScreen
import com.officialdev.queueease.ui.kiosk.KioskScreen
import com.officialdev.queueease.ui.staff.LoginScreen
import com.officialdev.queueease.ui.staff.StaffDeskScreen
import com.officialdev.queueease.ui.staff.StaffPickScreen
import com.officialdev.queueease.ui.start.StartScreen

/*
 * QueueEaseApp.kt - picks which screen to draw, based on vm.screen.
 * Also shows the message strip (vm.message) on top of any screen.
 */
@Composable
fun QueueEaseApp(vm: AppViewModel) {
    // Kiosk and Display screens stay on all day, so stop the screen from dimming.
    val view = LocalView.current
    val keepOn = vm.screen == Screen.Kiosk || vm.screen == Screen.Display
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    // The phone's back button. On the kiosk it does nothing (so customers can't wander off),
    // except closing a ticket that's on screen.
    BackHandler(enabled = vm.screen != Screen.Start) {
        if (vm.screen != Screen.Kiosk || vm.issued != null) vm.back()
    }

    Box(Modifier.fillMaxSize()) {
        when (vm.screen) {
            Screen.Start -> StartScreen(vm)
            Screen.Kiosk -> KioskScreen(vm)
            Screen.Customer -> CustomerScreen(vm)
            Screen.Login -> LoginScreen(vm)
            Screen.StaffPick -> StaffPickScreen(vm)
            Screen.StaffDesk -> StaffDeskScreen(vm)
            Screen.Display -> DisplayScreen(vm)
            Screen.Admin -> AdminScreen(vm)
        }
        vm.message?.let {
            Banner(it, vm.messageIsError, onClose = vm::dismissMessage, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
}
