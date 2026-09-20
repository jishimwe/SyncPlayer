package com.jpishimwe.syncplayer.ui.components

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * #122. Zeroes `window_animation_scale`, `transition_animation_scale` and
 * `animator_duration_scale` for the wrapped test(s) and restores whatever was there afterward.
 *
 * Android's own transition/animator scales give `ActivityScenario` launches and finishes real,
 * system-driven timing variance whenever they are not `0` (the device default is `1`). That
 * variance is what intermittently pushed `MiniPlayerBarTest` -- the instrumented suite's biggest
 * class by Activity-launch count -- past the 2-second grace window
 * `androidx.compose.ui.test.TestOwner.getAllSemanticsNodes` allows before it throws "No compose
 * hierarchies found in the app". See `MiniPlayerBarTest`'s `@ClassRule` for the full reasoning.
 *
 * Uses `UiAutomation.executeShellCommand` (available to any instrumented test via
 * [InstrumentationRegistry], no extra dependency) rather than a device-side `adb shell` call, so it
 * works the same way in CI as it does against a physical device.
 */
internal class DisableSystemAnimationsRule : TestRule {
    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        object : Statement() {
            override fun evaluate() {
                val original = ANIMATION_SETTINGS.associateWith { getScale(it) }
                try {
                    ANIMATION_SETTINGS.forEach { setScale(it, "0") }
                    base.evaluate()
                } finally {
                    original.forEach { (setting, scale) -> setScale(setting, scale) }
                }
            }
        }

    private fun getScale(setting: String): String =
        runShellCommand("settings get global $setting").trim()

    private fun setScale(
        setting: String,
        scale: String,
    ) {
        runShellCommand("settings put global $setting $scale")
    }

    /** Blocks until the shell command's output is fully drained, so callers see its real result. */
    private fun runShellCommand(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val descriptor = automation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
            stream.bufferedReader().readText()
        }
    }

    private companion object {
        val ANIMATION_SETTINGS =
            listOf(
                "window_animation_scale",
                "transition_animation_scale",
                "animator_duration_scale",
            )
    }
}
