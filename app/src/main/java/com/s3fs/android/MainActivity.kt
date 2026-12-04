package com.s3fs.android

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.s3fs.android.ui.S3fsApp
import com.s3fs.android.ui.S3fsViewModel
import com.s3fs.android.util.PermissionHelper

class MainActivity : ComponentActivity() {

    private val viewModel: S3fsViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions(this)
        viewModel.refreshLocalDirectory()
    }

    private val settingsIntentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions(this)
        viewModel.refreshLocalDirectory()
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions(this)
                viewModel.refreshLocalDirectory()
            }
        })

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            S3fsApp(
                viewModel = viewModel,
                windowSizeClass = windowSizeClass,
                onRequestNotifications = { requestNotificationPermission() },
                onRequestBatteryOptimization = {
                    runCatching {
                        settingsIntentLauncher.launch(PermissionHelper.batteryOptimizationIntent(this))
                    }
                },
                onRequestOverlay = {
                    runCatching {
                        settingsIntentLauncher.launch(PermissionHelper.overlaySettingsIntent(this))
                    }
                },
                onRequestStorage = { requestStoragePermission() }
            )
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else {
            viewModel.refreshPermissions(this)
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                settingsIntentLauncher.launch(PermissionHelper.allFilesAccessIntent(this))
            }
        } else {
            val perms = buildList {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.toTypedArray()
            permissionLauncher.launch(perms)
        }
    }
}
