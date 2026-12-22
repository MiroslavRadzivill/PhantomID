package com.neuromaniac.phantom

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.ui.Modifier
import com.neuromaniac.phantom.data.LocalAppContainer
import com.neuromaniac.phantom.data.prefs.ThemeMode
import com.neuromaniac.phantom.ui.navigation.PrivacyKitNavHost
import com.neuromaniac.phantom.ui.theme.PrivacyKitTheme
import top.yukonga.miuix.kmp.basic.Surface

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2001)
        }

        val container = (application as PrivacyKitApplication).container

        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                val themeMode by container.appPreferences.themeMode.collectAsState(initial = ThemeMode.DARK)
                val systemDark = isSystemInDarkTheme()
                val darkTheme = when (themeMode) {
                    ThemeMode.SYSTEM -> systemDark
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
                PrivacyKitTheme(darkTheme = darkTheme) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        PrivacyKitNavHost()
                    }
                }
            }
        }
    }
}
