package dev.omalauncher.ui.home

import org.junit.Assert.*
import org.junit.Test

class CliVisualMetricsTest {
    @Test fun aggregateCpuIsBoundedAndRejectsBadSamples() {
        val before = parseCliCpu("cpu  10 0 20 70 0 0 0 0")
        val after = parseCliCpu("cpu  20 0 30 150 0 0 0 0")
        assertEquals(20, cliCpuPercent(before, after))
        assertEquals(0, cliCpuPercent(CliCpuSample(100, 50), CliCpuSample(200, 150)))
        assertEquals(100, cliCpuPercent(CliCpuSample(100, 50), CliCpuSample(200, 50)))
        assertNull(cliCpuPercent(before, before))
        assertNull(cliCpuPercent(CliCpuSample(100, 50), CliCpuSample(120, 100)))
        assertNull(parseCliCpu("cpu0  10 0 20 70"))
        assertNull(parseCliCpu("cpu -1 0 20 70"))
    }
    @Test fun validPercentAndProcessRows() {
        assertEquals(50, cliUsage(50, 100))
        assertNull(cliUsage(1, 0))
        assertNull(cliUsage(101, 100))
        assertEquals(CliProcess(23, 1024L, "bash"), parseCliProcess(" 23  1024 bash"))
        assertNull(parseCliProcess("ps: permission denied"))
    }
    @Test fun processCpuIsNormalizedAndRejectsImpossibleSamples() {
        assertEquals(25.0, parseCliProcessCpu("23 1024 200.0 bash", 8)?.cpuAverage ?: -1.0, 0.001)
        assertNull(parseCliProcessCpu("23 1024 10000.0 bash", 8)?.cpuAverage)
        assertNull(parseCliProcessCpu("23 1024 NaN bash", 8)?.cpuAverage)
    }
    @Test fun liveSamplingRejectsPidReuseAndInvalidRates() {
        assertEquals(25.0, processIntervalCpu(CliProcessTicks(1, 100), CliProcessTicks(1, 200), 1000, 100, 4) ?: -1.0, .001)
        assertNull(processIntervalCpu(CliProcessTicks(1, 100), CliProcessTicks(2, 200), 1000, 100, 4))
        assertNull(processIntervalCpu(CliProcessTicks(1, 100), CliProcessTicks(1, 20000), 1000, 100, 4))
        assertEquals(1000L, cliBytesPerSecond(100, 2100, 2000))
        assertNull(cliBytesPerSecond(100, 10, 2000))
    }
}
