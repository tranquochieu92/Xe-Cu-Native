package com.salonxecu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.salonxecu.app.ui.MainScreen
import com.salonxecu.app.ui.MainViewModel
import com.salonxecu.app.ui.SalonXeCuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val state by vm.state.collectAsState()
            SalonXeCuTheme(darkTheme = state.darkMode) {
                MainScreen(vm = vm)
            }
        }
    }
}
