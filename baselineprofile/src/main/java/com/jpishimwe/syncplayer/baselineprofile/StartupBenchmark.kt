package com.jpishimwe.syncplayer.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold-start timing with and without the baseline profile — the before/after evidence for
 * PERF-A1 / #84. Run with `:baselineprofile:connectedBenchmarkReleaseAndroidTest`.
 *
 * - [startupNoCompilation] is the "before": everything interpreted then JIT'd on first use.
 * - [startupBaselineProfile] is the "after": the shipped profile is AOT-compiled at install.
 *
 * See [ScrollBenchmark] for the AGP 9.0.1 `benchmarkRelease` R8 limitation that currently blocks
 * both benchmark classes from running.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun startupNoCompilation() = measureStartup(CompilationMode.None())

    @Test
    fun startupBaselineProfile() =
        measureStartup(CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require))

    private fun measureStartup(compilationMode: CompilationMode) =
        rule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                // Pre-grant so no permission dialog steals foreground and stalls launch confirmation.
                device.executeShellCommand(
                    "pm grant $PACKAGE_NAME android.permission.READ_MEDIA_AUDIO",
                )
                pressHome()
            },
        ) {
            startActivityAndWait()
        }

    private companion object {
        const val PACKAGE_NAME = "com.jpishimwe.syncplayer"
    }
}
