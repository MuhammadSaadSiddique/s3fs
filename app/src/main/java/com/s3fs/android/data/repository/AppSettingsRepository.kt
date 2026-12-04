package com.s3fs.android.data.repository

import com.s3fs.android.data.local.SecureCredentialStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

data class AppSettings(
    val autoAdaptiveNetwork: Boolean = true,
    val manualParallelParts: Int = 6,
    val manualPartSizeMb: Int = 8,
    val maxRetries: Int = 8,
    val healthCheckIntervalSec: Int = 15,
    val floatingOverlayEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean = false,
    val defaultLocalPath: String? = null
)

class AppSettingsRepository(private val store: SecureCredentialStore) {

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        return AppSettings(
            autoAdaptiveNetwork = store.getBoolean("set_auto_net", true),
            manualParallelParts = store.getInt("set_manual_parts", 6).coerceIn(1, 16),
            manualPartSizeMb = store.getInt("set_manual_part_mb", 8).coerceIn(5, 64),
            maxRetries = store.getInt("set_max_retries", 8).coerceIn(1, 30),
            healthCheckIntervalSec = store.getInt("set_health_sec", 15).coerceIn(5, 120),
            floatingOverlayEnabled = store.getBoolean("set_overlay", false),
            themeMode = runCatching {
                ThemeMode.valueOf(store.getString("set_theme", ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            onboardingCompleted = store.getBoolean("set_onboarding_done", false),
            defaultLocalPath = store.getString("set_default_local", null)
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        store.putBoolean("set_auto_net", next.autoAdaptiveNetwork)
        store.putInt("set_manual_parts", next.manualParallelParts)
        store.putInt("set_manual_part_mb", next.manualPartSizeMb)
        store.putInt("set_max_retries", next.maxRetries)
        store.putInt("set_health_sec", next.healthCheckIntervalSec)
        store.putBoolean("set_overlay", next.floatingOverlayEnabled)
        store.putString("set_theme", next.themeMode.name)
        store.putBoolean("set_onboarding_done", next.onboardingCompleted)
        store.putString("set_default_local", next.defaultLocalPath)
        _settings.value = next
    }
}
