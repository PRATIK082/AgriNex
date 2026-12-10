package com.agrinex.soil

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.agrinex.soil.ui.AgriNexRoot
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.theme.AgriNexTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AgriNexTheme {
                val viewModel: SoilViewModel = viewModel()
                AgriNexRoot(viewModel)
            }
        }
    }
}
