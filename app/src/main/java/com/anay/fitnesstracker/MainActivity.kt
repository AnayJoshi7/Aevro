package com.anay.fitnesstracker

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.firebase.appcheck.debug.BuildConfig
import com.anay.fitnesstracker.ui.theme.FitnessTrackerTheme
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.initialize


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        Firebase.initialize(context = this)
        Firebase.appCheck.installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
        Firebase.appCheck.getAppCheckToken(true)
            .addOnSuccessListener { result ->
                Log.d("AevroAppCheck", "App Check token acquired (length=${result.token.length})")
            }
            .addOnFailureListener { e ->
                Log.e("AevroAppCheck", "App Check error", e)
            }
        super.onCreate(savedInstanceState)

        // Ensure status bar and navigation bar icons remain bright white
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.isAppearanceLightStatusBars = false
        windowInsetsController.isAppearanceLightNavigationBars = false

        setContent {
            FitnessTrackerTheme(darkTheme = true) { // Force Compose theme dark
                FitnessAppNavHost()
            }
        }
    }
}