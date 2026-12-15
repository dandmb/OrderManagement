package com.carbookr.ordermanagement

import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules

class ModularityTest {

    @Test
    fun `application modules respect Spring Modulith boundaries`() {
        ApplicationModules.of(Application::class.java).verify()
    }
}
