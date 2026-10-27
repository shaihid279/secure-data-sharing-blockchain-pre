package com.securedata.sdshare.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkServiceTest {

    @Test
    void producesAllMeasurements() {
        BenchmarkService.Report report = new BenchmarkService().run(new int[]{1}, 2);
        assertEquals(1, report.sizes().size());
        assertEquals(5, report.operations().size());
        assertEquals(2, report.mining().size());
        assertTrue(report.sizes().get(0).encryptMs() >= 0);
        assertTrue(report.mining().get(1).attempts() >= 1);
        assertEquals("1 MB", report.sizeLabels());
    }
}