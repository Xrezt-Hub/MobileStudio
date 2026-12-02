package com.mobilestudio.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.mobilestudio.app.core.AppSettings

class StudioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        applyNightMode(AppSettings(this).themeMode)
    }

    companion object {
        /** Keeps system dialogs and widgets in step with the in-app theme. */
        fun applyNightMode(themeMode: String) {
            AppCompatDelegate.setDefaultNightMode(
                if (themeMode == "light") AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
            )
        }
    }
}
