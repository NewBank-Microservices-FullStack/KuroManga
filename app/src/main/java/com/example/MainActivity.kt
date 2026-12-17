package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.remote.HeadlessWebScraper
import com.example.ui.KuroMangaApp
import com.example.ui.MangaViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    HeadlessWebScraper.attachHostActivity(this)
    enableEdgeToEdge()
    setContent {
      val viewModel: MangaViewModel = viewModel()
      val amoledMode by viewModel.amoledModeEnabled.collectAsStateWithLifecycle()

      MyApplicationTheme(
        darkTheme = true,
        dynamicColor = false,
        amoledBlack = amoledMode
      ) {
        Surface(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
          color = MaterialTheme.colorScheme.background
        ) {
          KuroMangaApp(viewModel = viewModel)
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    HeadlessWebScraper.attachHostActivity(this)
  }

  override fun onStop() {
    super.onStop()
    HeadlessWebScraper.onHostStopped(this)
  }

  override fun onDestroy() {
    HeadlessWebScraper.detachHostActivity(this)
    super.onDestroy()
  }
}
