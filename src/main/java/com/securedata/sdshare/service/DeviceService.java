package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.HashUtil;
import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.Device;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.DeviceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real IoT ingestion. A device authenticates with an API key and posts readings. Readings are buffered and,
 * every {@value #BATCH_SIZE} readings, written to a CSV file that is encrypted for the device owner.
 * The device never needs a secret key: encryption only uses the owner's PUBLIC key.
 */
@Service
public class DeviceService {

    public static final int BATCH_SIZE = 20;

    public record CreatedDevice(Device device, String apiKey) {
    }

    private final DeviceRepository devices;
    private final FileService fileService;
    private final BlockchainService chain;
    private final NotificationService notifications;
    private final SecurityAlertService alerts;
    private final Map<Long, List<String>> buffers = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public DeviceService(DeviceRepository devices, FileService fileService, BlockchainService chain,
                         NotificationService notifications, SecurityAlertService alerts) {
        this.devices = devices;
        this.fileService = fileService;
        this.chain = chain;
        this.notifications = notifications;
        this.alerts = alerts;
    }

    /** The plain API key is returned exactly once. Only its SHA-256 hash is stored. */
    public CreatedDevice register(User owner, String name, String sensorType) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty() || cleanName.length() > 100) {
            throw new IllegalArgumentException("Device name is required and must be at most 100 characters.");
        }
        if (!IotSimulatorService.sensorTypes().containsKey(sensorType)) {
            throw new IllegalArgumentException("Please choose a valid sensor type.");
        }
        byte[] raw = new byte[24];
        random.nextBytes(raw);
        String apiKey = "sds_" + HexFormat.of().formatHex(raw);

        Device device = new Device();
        device.setOwner(owner);
        device.setName(cleanName);
        device.setSensorType(sensorType);
        device.setApiKeyHash(HashUtil.sha256Hex(apiKey));
        device = devices.save(device);
        chain.record(TxType.DEVICE_REGISTERED, null, owner.getId(), owner.getEmail(), null,
                "IoT device '" + cleanName + "' registered (" + sensorType + ")");
        return new CreatedDevice(device, apiKey);
    }

    /** Returns the number of readings now waiting in the buffer (0 when a batch was just encrypted and stored). */
    public int ingest(String apiKey, Double value, String unit) {
        if (apiKey == null || apiKey.isBlank()) {
            alerts.record(null, AlertType.INVALID_DEVICE_KEY, Severity.WARNING, null, null,
                    "A request to the device API was sent without an API key");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing device key.");
        }
        Device device = devices.findByApiKeyHash(HashUtil.sha256Hex(apiKey.trim())).orElse(null);
        if (device == null) {
            alerts.record(null, AlertType.INVALID_DEVICE_KEY, Severity.WARNING, null, null,
                    "A request to the device API used an invalid API key");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid device key.");
        }
        return addReading(device, value, unit);
    }

    /**
     * A reading that the signed-in owner forwards from a device connected to his own browser (Bluetooth or USB).
     * The caller must already have checked that the device belongs to the owner.
     */
    public int ingestLive(Device device, Double value, String unit) {
        return addReading(device, value, unit);
    }

    private int addReading(Device device, Double value, String unit) {
        if (value == null || !Double.isFinite(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The reading must be a finite number.");
        }
        String cleanUnit = unit == null ? "" : unit.replaceAll("[^A-Za-z0-9%/ ]", "").trim();
        if (cleanUnit.isEmpty()) {
            cleanUnit = IotSimulatorService.unitOf(device.getSensorType());
        }

        List<String> buffer = buffers.computeIfAbsent(device.getId(), id -> new ArrayList<>());
        int size;
        synchronized (buffer) {
            buffer.add(LocalDateTime.now().withNano(0) + "," + String.format(Locale.ENGLISH, "%.3f", value) + "," + cleanUnit);
            size = buffer.size();
        }
        device.setLastSeenAt(LocalDateTime.now());
        device.setReadingsCount(device.getReadingsCount() + 1);
        devices.save(device);

        if (size >= BATCH_SIZE) {
            flush(device);
            return 0;
        }
        return size;
    }

    /** Encrypts all buffered readings of the device into one file owned by the device owner. */
    public StoredFile flush(Device device) {
        List<String> buffer = buffers.get(device.getId());
        List<String> lines;
        if (buffer == null) {
            throw new IllegalStateException("There are no buffered readings for this device.");
        }
        synchronized (buffer) {
            if (buffer.isEmpty()) {
                throw new IllegalStateException("There are no buffered readings for this device.");
            }
            lines = new ArrayList<>(buffer);
            buffer.clear();
        }
        StringBuilder csv = new StringBuilder("device_id,timestamp,value,unit\n");
        for (String line : lines) {
            csv.append("DEV-").append(device.getId()).append(',').append(line).append('\n');
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        String fileName = "device_" + device.getName().replaceAll("[^A-Za-z0-9]", "_") + "_" + stamp + ".csv";
        StoredFile file = fileService.encryptAndStore(device.getOwner(), fileName,
                csv.toString().getBytes(StandardCharsets.UTF_8), IotSimulatorService.categoryOf(device.getSensorType()),
                "Readings from device '" + device.getName() + "' (" + lines.size() + " readings)");
        device.setFilesCreated(device.getFilesCreated() + 1);
        devices.save(device);
        notifications.notify(device.getOwner(), "Device '" + device.getName() + "' stored " + lines.size()
                + " new encrypted readings.", "/owner/files");
        return file;
    }

    public int buffered(Long deviceId) {
        List<String> buffer = buffers.get(deviceId);
        if (buffer == null) {
            return 0;
        }
        synchronized (buffer) {
            return buffer.size();
        }
    }

    public List<Device> ownedBy(User owner) {
        return devices.findByOwnerOrderByCreatedAtDesc(owner);
    }

    public Device getOwned(Long id, User owner) {
        Device device = devices.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found."));
        if (!device.getOwner().getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this device.");
        }
        return device;
    }

    public void delete(Device device) {
        buffers.remove(device.getId());
        devices.delete(device);
    }
}