package space.woodpeckersnest.conkyremote

import org.junit.Assert.assertEquals
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig

class ThresholdConfigTest {

    @Test
    fun testThresholdConfigDefaultValues() {
        val config = ThresholdConfig()
        assertEquals(80.0f, config.cpuWarningPercent, 0.01f)
        assertEquals(75.0f, config.ramWarningPercent, 0.01f)
        assertEquals(75.0f, config.diskWarningPercent, 0.01f)
    }

    @Test
    fun testThresholdConfigCustomValues() {
        val config = ThresholdConfig(
            cpuWarningPercent = 85.0f,
            ramWarningPercent = 80.0f,
            diskWarningPercent = 90.0f
        )
        assertEquals(85.0f, config.cpuWarningPercent, 0.01f)
        assertEquals(80.0f, config.ramWarningPercent, 0.01f)
        assertEquals(90.0f, config.diskWarningPercent, 0.01f)
    }
}
