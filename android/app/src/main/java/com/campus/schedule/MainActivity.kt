package com.campus.schedule

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.campus.schedule.ui.CampusThemes
import com.campus.schedule.widget.CampusWidgetUpdater

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 由系统调度刷新率并适配导航栏
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }


        setContent {
            val vm: CampusViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val preset = CampusThemes.byId(state.extras.themeId)
            val colors = if (isSystemInDarkTheme()) preset.dark else preset.light
            MaterialTheme(colorScheme = colors) {
                CampusApp(viewModel = vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        CampusWidgetUpdater.refreshAll(applicationContext)
    }

}
