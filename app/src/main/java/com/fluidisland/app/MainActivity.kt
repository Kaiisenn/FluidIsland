package com.fluidisland.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.service.IslandService
import com.fluidisland.app.shizuku.ShizukuStatusBarController
import com.fluidisland.app.ui.dashboard.Dashboard
import com.fluidisland.app.ui.onboarding.HelloOnboarding
import com.fluidisland.app.ui.theme.FluidColors
import com.fluidisland.app.ui.theme.FluidTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is dark-glass only, so the system bars are always transparent with light icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            FluidTheme {
                AppRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuStatusBarController.refresh()
        // Opening the app is a safe moment to (re)start the overlay: we are in the foreground, so the
        // foreground-service start is always allowed. start() itself checks master switch + overlay permission.
        if (SettingsRepository.current.onboardingDone) IslandService.start(this)
    }
}

/**
 * onboardingDone == false  → the cursive "Hello" flow (first launch, or replayed from Diagnostics)
 * onboardingDone == true   → the dashboard. Finishing the flow persists the flag, so it never forces itself again.
 */
@Composable
private fun AppRoot() {
    val settings by SettingsRepository.flow.collectAsState()
    val ctx = LocalContext.current

    Box(Modifier.fillMaxSize().background(FluidColors.Bg)) {
        AnimatedContent(
            targetState = settings.onboardingDone,
            transitionSpec = {
                (fadeIn(tween(460)) + scaleIn(tween(460), initialScale = 0.94f)) togetherWith
                    (fadeOut(tween(280)) + scaleOut(tween(280), targetScale = 1.05f))
            },
            label = "root"
        ) { done ->
            if (done) {
                Dashboard()
            } else {
                HelloOnboarding(
                    onFinish = {
                        SettingsRepository.update { it.copy(onboardingDone = true) }
                        IslandService.start(ctx)
                    }
                )
            }
        }
    }
}
