package com.securedata.sdshare.service;

import com.securedata.sdshare.model.DataCategory;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataValidatorTest {

    private final DataValidator validator = new DataValidator();

    private DataValidator.Result check(String name, String content, DataCategory section) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return validator.validate(name, bytes.length, bytes, section);
    }

    @Test
    void everySimulatedSensorFileFitsOnlyItsOwnSection() {
        IotSimulatorService simulator = new IotSimulatorService();
        for (String type : IotSimulatorService.sensorTypes().keySet()) {
            IotSimulatorService.SimulatedFile file = simulator.generate(type, 100);
            DataCategory own = DataCategory.parse(file.category());
            assertTrue(validator.validate(file.name(), file.data().length, file.data(), own).ok(), type);
            for (DataCategory other : DataCategory.values()) {
                if (other.isTabular() && other != own) {
                    assertFalse(validator.validate(file.name(), file.data().length, file.data(), other).ok(),
                            type + " must not be accepted in " + other);
                }
            }
        }
    }

    @Test
    void wrongSectionMessageNamesTheCorrectSection() {
        DataValidator.Result result = check("log.csv", "time,speed_kmph\n1,60\n2,65\n3,70\n", DataCategory.TEMPERATURE);
        assertFalse(result.ok());
        assertTrue(result.message().contains("Vehicle Speed Data"));
    }

    @Test
    void valuesOutsideTheExpectedRangeAreRefused() {
        assertFalse(check("t.csv", "time,temp\n1,480\n2,490\n3,500\n", DataCategory.TEMPERATURE).ok());
        assertTrue(check("t.csv", "time,temp\n1,22.5\n2,23.1\n3,24\n", DataCategory.TEMPERATURE).ok());
    }

    @Test
    void jsonReadingsAreChecked() {
        assertTrue(check("t.json", "[{\"temperature\":22.5},{\"temperature\":23.5}]", DataCategory.TEMPERATURE).ok());
        assertFalse(check("t.json", "[{\"speed\":60},{\"speed\":70}]", DataCategory.TEMPERATURE).ok());
        assertFalse(check("t.json", "not json at all", DataCategory.TEMPERATURE).ok());
    }

    @Test
    void mediaFilesMustMatchTheirSectionAndSignature() {
        byte[] mp4 = new byte[64];
        System.arraycopy("ftypisom".getBytes(StandardCharsets.US_ASCII), 0, mp4, 4, 8);
        assertTrue(validator.validate("clip.mp4", 5_000_000, mp4, DataCategory.VIDEO).ok());

        DataValidator.Result inTemperature = validator.validate("clip.mp4", 5_000_000, mp4, DataCategory.TEMPERATURE);
        assertFalse(inTemperature.ok());
        assertTrue(inTemperature.message().contains("Videos"));

        assertFalse(validator.validate("fake.mp4", 1000, "just text".getBytes(StandardCharsets.UTF_8), DataCategory.VIDEO).ok());
        assertFalse(validator.validate("clip.mp4", 300L * 1024 * 1024, mp4, DataCategory.VIDEO).ok());
        assertTrue(validator.validate("a.pdf", 500, "%PDF-1.7".getBytes(StandardCharsets.UTF_8), DataCategory.DOCUMENT).ok());
    }

    @Test
    void unknownTypesAndBinaryDataAreRefused() {
        assertFalse(check("run.exe", "MZ", DataCategory.OTHER).ok());
        assertFalse(validator.validate("a.csv", 5, new byte[]{1, 0, 2, 0, 3}, DataCategory.TEMPERATURE).ok());
        assertTrue(check("notes.xml", "<a/>", DataCategory.OTHER).ok());
    }
}