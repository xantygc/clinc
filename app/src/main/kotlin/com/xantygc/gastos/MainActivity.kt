package com.xantygc.gastos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.xantygc.gastos.ui.GastosNavHost
import com.xantygc.gastos.ui.theme.GastosTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GastosApplication
        setContent { GastosTheme { GastosNavHost(app) } }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.cloud?.sync?.run() }
        }
    }
}
