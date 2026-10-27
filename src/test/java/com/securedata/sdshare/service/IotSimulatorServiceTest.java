package com.securedata.sdshare.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IotSimulatorServiceTest {

    private final IotSimulatorService simulator = new IotSimulatorService();

    @Test
    void generatesCsvWithHeaderAndRequestedRows() {
        IotSimulatorService.SimulatedFile file = simulator.generate("TEMPERATURE", 50);
        String[] lines = new String(file.data(), StandardCharsets.UTF_8).split("\n");
        assertEquals(51, lines.length);
        assertTrue(lines[0].startsWith("device_id,timestamp,temperature_c"));
        assertTrue(file.name().endsWith(".csv"));
        assertEquals("IoT Sensor Data", file.category());
    }

    @Test
    void clampsRowCountAndRejectsUnknownSensors() {
        assertEquals(11, new String(simulator.generate("HUMIDITY", 1).data(), StandardCharsets.UTF_8).split("\n").length);
        assertThrows(IllegalArgumentException.class, () -> simulator.generate("UNKNOWN", 20));
    }
}