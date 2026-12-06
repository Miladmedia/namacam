package ir.miladmedia.namacam

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ir.miladmedia.namacam.camera.CameraEngine
import ir.miladmedia.namacam.ui.screens.CameraScreen
import ir.miladmedia.namacam.ui.screens.SettingsScreen
import ir.miladmedia.namacam.ui.theme.NamaCamTheme
import ir.miladmedia.namacam.ui.theme.NamaColors

class MainActivity : ComponentActivity() {

    private lateinit var engine: CameraEngine
    private var permissionsGranted by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionsGranted = results[Manifest.permission.CAMERA] == true
        if (permissionsGranted) engine.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = CameraEngine(this)
        permissionsGranted = hasRequiredPermissions()
        if (!permissionsGranted) {
            requestPermissions()
        }

        setContent {
            NamaCamTheme {
                var showSettings by remember { mutableStateOf(false) }
                if (!permissionsGranted) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(NamaColors.PureBlack),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "برای استفاده از نماکم دسترسی دوربین و میکروفون لازم است",
                                color = Color.White
                            )
                            Button(
                                onClick = { requestPermissions() },
                                colors = ButtonDefaults.buttonColors(containerColor = NamaColors.LeicaAmber)
                            ) {
                                Text("اعطای دسترسی", color = Color.Black)
                            }
                        }
                    }
                } else if (showSettings) {
                    SettingsScreen(
                        engine = engine,
                        onBack = { showSettings = false }
                    )
                } else {
                    CameraScreen(
                        engine = engine,
                        onOpenSettings = { showSettings = true }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (permissionsGranted) engine.start()
    }

    override fun onPause() {
        engine.stop()
        super.onPause()
    }

    private fun hasRequiredPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissions() {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        )
    }
}
