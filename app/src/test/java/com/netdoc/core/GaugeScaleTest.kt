package com.netdoc.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GaugeScaleTest {
    @Test fun smallSpeedUsesSmallestDial() = assertEquals(50.0, GaugeScale.scaleFor(30.0, 50.0), 0.0)

    @Test fun dialGrowsWhenSpeedExceedsIt() = assertEquals(100.0, GaugeScale.scaleFor(60.0, 50.0), 0.0)

    @Test fun dialNeverShrinks() = assertEquals(250.0, GaugeScale.scaleFor(10.0, 250.0), 0.0)

    @Test fun capsAtTopStep() = assertEquals(5000.0, GaugeScale.scaleFor(9000.0, 50.0), 0.0)
}
