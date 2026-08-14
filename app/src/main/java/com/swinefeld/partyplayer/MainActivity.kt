package com.swinefeld.partyplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.swinefeld.partyplayer.auth.AuthManager
import com.swinefeld.partyplayer.ui.MainViewModel
import com.swinefeld.partyplayer.ui.PartyPlayerRoot
import com.swinefeld.partyplayer.ui.theme.PartyPlayerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var authManager: AuthManager

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (data == null) {
            Toast.makeText(this, "Login cancelled", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            authManager.handleRedirect(data)
                .onSuccess {
                    Toast.makeText(this@MainActivity, "Connected to Spotify", Toast.LENGTH_SHORT).show()
                    ServiceLocator.remote.connect(this@MainActivity)
                }
                .onFailure {
                    Toast.makeText(this@MainActivity, "Login failed: ${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* best-effort; service still runs without the posted notification */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        authManager = ServiceLocator.createAuthManager(this)
        maybeRequestNotificationPermission()

        setContent {
            val vm: MainViewModel = viewModel()
            PartyPlayerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PartyPlayerRoot(vm = vm, onLogin = ::startLogin)
                }
            }
        }
    }

    private fun startLogin() {
        if (BuildConfig.SPOTIFY_CLIENT_ID.isBlank()) {
            Toast.makeText(
                this,
                "Spotify Client ID not configured. See SETUP.md (spotify.properties).",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        authLauncher.launch(authManager.createAuthIntent())
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        authManager.dispose()
        super.onDestroy()
    }
}
