package com.ni6hant.camera_to_pdf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ni6hant.camera_to_pdf.ui.navigation.AppNavHost
import com.ni6hant.camera_to_pdf.ui.theme.CameraToPdfTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CameraToPdfTheme {
                AppNavHost(container = (application as CameraToPdfApp).container)
            }
        }
    }
}
