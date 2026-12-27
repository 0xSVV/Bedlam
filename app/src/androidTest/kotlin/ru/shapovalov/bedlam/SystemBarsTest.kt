package ru.shapovalov.bedlam

import android.content.res.Configuration
import android.os.SystemClock
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.theme.ThemeMode
import ru.shapovalov.bedlam.di.appComponent

@RunWith(AndroidJUnit4::class)
class SystemBarsTest {
    @Test
    fun iconsFollowLightAndDarkThemeAfterActivityRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val preferences = instrumentation.targetContext.appComponent.appearancePreferences
        val originalTheme = runBlocking { preferences.settings.first().themeMode }
        val originalMode = device.executeShellCommand("cmd uimode night").substringAfter(":").trim()
        check(originalMode in setOf("auto", "no", "yes", "custom"))
        // Some Android 10 system images explicitly lock night mode. Exercise both themes
        // through the app setting on those devices, including an actual recreation.
        val locked = device.executeShellCommand("dumpsys uimode").contains("mNightModeLocked=true")
        try {
            runBlocking { preferences.setThemeMode(ThemeMode.System) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                for (darkTheme in listOf(false, true)) {
                    if (locked) {
                        runBlocking { preferences.setThemeMode(if (darkTheme) ThemeMode.Dark else ThemeMode.Light) }
                        scenario.recreate()
                    } else {
                        device.executeShellCommand("cmd uimode night ${if (darkTheme) "yes" else "no"}")
                    }
                    val deadline = SystemClock.uptimeMillis() + 5_000
                    var verified = false
                    while (!verified && SystemClock.uptimeMillis() < deadline) {
                        scenario.onActivity { activity ->
                            val nightMode = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                            val expected = if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                            verified = (locked || nightMode == expected) &&
                                controller.isAppearanceLightStatusBars == !darkTheme &&
                                controller.isAppearanceLightNavigationBars == !darkTheme
                        }
                        if (!verified) SystemClock.sleep(100)
                    }
                    assertTrue("System bars did not follow theme (dark=$darkTheme, locked=$locked)", verified)
                }
            }
        } finally {
            if (!locked) device.executeShellCommand("cmd uimode night $originalMode")
            runBlocking { preferences.setThemeMode(originalTheme) }
            device.pressHome()
        }
    }
}
