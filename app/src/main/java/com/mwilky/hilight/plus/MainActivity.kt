@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mwilky.hilight.plus.ui.HiLightPlusTheme
import com.mwilky.hilight.plus.ui.MainAppNavigation
import com.mwilky.hilight.plus.ui.MainViewModel
import com.mwilky.hilight.plus.ui.OnboardingScreen

class MainActivity : ComponentActivity() {

    // Set by the "pair again" notification; the connect screen opens and clears it.
    private var openConnect by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openConnect = intent.getBooleanExtra(EXTRA_OPEN_CONNECT, false)

        refreshDiagnostics()

        setContent {
            HiLightPlusTheme {
                val mainViewModel: MainViewModel = viewModel()
                val isOnboardingCompleted by mainViewModel.isOnboardingCompleted.collectAsStateWithLifecycle(
                    initialValue = null
                )

                when (isOnboardingCompleted) {
                    null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            LoadingIndicator()
                        }
                    }

                    false -> {
                        OnboardingScreen(onComplete = mainViewModel::completeOnboarding)
                    }

                    true -> {
                        MainAppNavigation(
                            openConnect = openConnect,
                            onConnectOpened = { openConnect = false },
                            viewModel = mainViewModel
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_CONNECT, false)) openConnect = true
    }

    override fun onResume() {
        super.onResume()
        refreshDiagnostics()
    }

    private fun refreshDiagnostics() {
        LightController.get(this).refreshStatus()
        NativeHiLightDetector.check(this)
    }

    companion object {
        private const val EXTRA_OPEN_CONNECT = "open_connect"

        /** Opens the app at the connect screen, to pair again. */
        fun connectIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_CONNECT, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
