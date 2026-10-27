package com.securedata.sdshare.web;

import com.securedata.sdshare.service.DeviceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Endpoint used by real IoT devices (for example an ESP32). Authenticated with the X-Device-Key header. */
@RestController
@RequestMapping("/api/iot")
public class DeviceApiController {

    public record ReadingRequest(@NotNull Double value, @Size(max = 10) String unit) {
    }

    private final DeviceService devices;

    public DeviceApiController(DeviceService devices) {
        this.devices = devices;
    }

    @PostMapping("/readings")
    public ResponseEntity<Map<String, Object>> reading(
            @RequestHeader(value = "X-Device-Key", required = false) String deviceKey,
            @Valid @RequestBody ReadingRequest body) {
        int buffered = devices.ingest(deviceKey, body.value(), body.unit());
        return ResponseEntity.ok(Map.<String, Object>of(
                "status", buffered == 0 ? "stored-encrypted" : "buffered",
                "buffered", buffered,
                "batchSize", DeviceService.BATCH_SIZE));
    }
}