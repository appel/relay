package com.example.share

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.data.settings.AppIconStyle

object AppIconManager {

    private const val ALIAS_AUTO = "com.example.LauncherAuto"
    private const val ALIAS_DARK_FILL = "com.example.LauncherDarkFill"
    private const val ALIAS_WHITE_FILL = "com.example.LauncherWhiteFill"

    fun applyIconStyle(context: Context, style: AppIconStyle) {
        val pm = context.packageManager
        val pkg = context.packageName

        val mapping = listOf(
            ALIAS_AUTO to (style == AppIconStyle.AUTO),
            ALIAS_DARK_FILL to (style == AppIconStyle.DARK_FILL),
            ALIAS_WHITE_FILL to (style == AppIconStyle.WHITE_FILL)
        )

        // Enable the selected alias first so the launcher always has an active entry point
        mapping.sortedByDescending { it.second }.forEach { (className, enabled) ->
            val component = ComponentName(pkg, className)
            val newState = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    component,
                    newState,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
