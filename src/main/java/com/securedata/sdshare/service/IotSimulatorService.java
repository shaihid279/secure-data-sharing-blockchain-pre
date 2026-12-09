package com.securedata.sdshare.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Generates realistic CSV files for the "simulated IoT data" scenario of the project. */
@Service
public class IotSimulatorService {

    /** The category is the code of a {@link com.securedata.sdshare.model.DataCategory}. */
    public record SimulatedFile(String name, byte[] data, String category) {
    }

    private record Sensor(String column, String unit, double min, double max, String category) {
    }

    private static final Map<String, Sensor> SENSORS = Map.of(
            "TEMPERATURE", new Sensor("temperature", "C", 18, 38, "TEMPERATURE"),
            "HUMIDITY", new Sensor("humidity", "%", 30, 90, "HUMIDITY"),
            "SOIL_MOISTURE", new Sensor("soil_moisture", "%", 10, 60, "SOIL_MOISTURE"),
            "SMART_METER", new Sensor("energy", "kWh", 0.1, 3.5, "ENERGY"),
            "VEHICLE_SPEED", new Sensor("speed", "kmph", 20, 110, "VEHICLE_SPEED"),
            "HEART_RATE", new Sensor("heart_rate", "bpm", 58, 110, "HEART_RATE"));

    public static Map<String, String> sensorTypes() {
        return Map.of("TEMPERATURE", "Temperature sensor", "HUMIDITY", "Humidity sensor",
                "SOIL_MOISTURE", "Soil moisture sensor", "SMART_METER", "Smart energy meter",
                "VEHICLE_SPEED", "Vehicle speed sensor", "HEART_RATE", "Heart rate monitor");
    }

    public static String categoryOf(String sensorType) {
        Sensor sensor = SENSORS.get(sensorType);
        return sensor == null ? "OTHER" : sensor.category();
    }

    public static String unitOf(String sensorType) {
        Sensor sensor = SENSORS.get(sensorType);
        return sensor == null ? "" : sensor.unit();
    }

    public SimulatedFile generate(String sensorType, int rows) {
        Sensor sensor = SENSORS.get(sensorType);
        if (sensor == null) {
            throw new IllegalArgumentException("Unknown sensor type.");
        }
        int count = Math.max(10, Math.min(rows, 5000));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        String deviceId = "DEV-" + (1000 + rnd.nextInt(9000));
        LocalDateTime start = LocalDateTime.now().minusMinutes(count);
        DateTimeFormatter iso = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

        StringBuilder csv = new StringBuilder("device_id,timestamp,")
                .append(sensor.column()).append("_").append(sensor.unit().toLowerCase(Locale.ROOT))
                .append(",battery_percent,signal_dbm\n");
        double value = (sensor.min() + sensor.max()) / 2;
        for (int i = 0; i < count; i++) {
            value += rnd.nextDouble(-1, 1) * (sensor.max() - sensor.min()) * 0.03;
            value = Math.max(sensor.min(), Math.min(sensor.max(), value));
            csv.append(deviceId).append(',')
                    .append(start.plusMinutes(i).withNano(0).format(iso)).append(',')
                    .append(String.format(Locale.ENGLISH, "%.2f", value)).append(',')
                    .append(Math.max(5, 100 - (i * 95 / count))).append(',')
                    .append(-40 - rnd.nextInt(45)).append('\n');
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return new SimulatedFile("iot_" + sensorType.toLowerCase(Locale.ROOT) + "_" + stamp + ".csv",
                csv.toString().getBytes(StandardCharsets.UTF_8), sensor.category());
    }
}