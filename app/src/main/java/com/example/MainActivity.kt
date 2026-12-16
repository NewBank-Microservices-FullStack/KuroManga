package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.KuroMangaApp
import com.example.ui.MangaViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: MangaViewModel = viewModel()
      val amoledMode by viewModel.amoledModeEnabled.collectAsStateWithLifecycle()

      MyApplicationTheme(
        darkTheme = true,
        dynamicColor = false,
        amoledBlack = amoledMode
      ) {
        Surface(modifier = Modifier.fillMaxSize()) {
          KuroMangaApp(viewModel = viewModel)
        }
      }
    }
  }
}
