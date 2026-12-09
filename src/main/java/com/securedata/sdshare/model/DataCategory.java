package com.securedata.sdshare.model;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The data sections of the platform. Every file is stored in exactly one section, so Authorized Users can
 * browse and search by data type. Sensor sections also carry the rules used to check that an uploaded file
 * really contains that kind of data (expected column names and the plausible value range).
 */
public enum DataCategory {

    TEMPERATURE("Temperature Data", Group.SENSOR, Kind.TABULAR,
            "Temperature readings (CSV, JSON or TXT).", "csv,json,txt", 25, "temp,celsius,fahrenheit", -90, 150, "degrees"),
    HUMIDITY("Humidity Data", Group.SENSOR, Kind.TABULAR,
            "Relative humidity readings in percent.", "csv,json,txt", 25, "humid,rh=", 0, 100, "percent"),
    SOIL_MOISTURE("Soil Moisture Data", Group.SENSOR, Kind.TABULAR,
            "Soil moisture readings in percent.", "csv,json,txt", 25, "soil,moist", 0, 100, "percent"),
    VEHICLE_SPEED("Vehicle Speed Data", Group.SENSOR, Kind.TABULAR,
            "Vehicle or machine speed readings (km/h or mph).", "csv,json,txt", 25, "speed,velocity,kmph,kph,mph,kmh", 0, 400, "km/h"),
    ENERGY("Smart Meter and Energy Data", Group.SENSOR, Kind.TABULAR,
            "Energy and power consumption readings (kWh, W).", "csv,json,txt", 25, "energy,kwh,power,watt,consum", 0, 100000, "kWh"),
    HEART_RATE("Heart Rate and Medical Data", Group.SENSOR, Kind.TABULAR,
            "Heart rate or pulse readings in beats per minute.", "csv,json,txt", 25, "heart,pulse,bpm", 20, 250, "bpm"),
    GPS("GPS and Location Data", Group.SENSOR, Kind.TABULAR,
            "Latitude and longitude tracks.", "csv,json,txt", 25, "lat=,lng=,lon=,long=,latitude,longitude,gps", -180, 180, "degrees"),
    DOCUMENT("Documents", Group.MEDIA, Kind.DOCUMENT,
            "PDF, Word and Excel documents.", "pdf,docx,xlsx", 25, "", 0, 0, ""),
    IMAGE("Images", Group.MEDIA, Kind.IMAGE,
            "PNG and JPG images.", "png,jpg,jpeg", 25, "", 0, 0, ""),
    VIDEO("Videos", Group.MEDIA, Kind.VIDEO,
            "MP4, WebM, MOV, M4V, MKV and AVI videos. Large files are encrypted in chunks.", "mp4,webm,mov,m4v,mkv,avi", 200, "", 0, 0, ""),
    OTHER("Other Data", Group.OTHER, Kind.ANY,
            "Any other data file (CSV, JSON, TXT, XML or LOG). No content check.", "csv,json,txt,xml,log", 25, "", 0, 0, "");

    public enum Group {
        SENSOR("IoT and sensor data"), MEDIA("Documents and media"), OTHER("Other");

        private final String label;

        Group(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public enum Kind {
        TABULAR, DOCUMENT, IMAGE, VIDEO, ANY
    }

    private final String label;
    private final Group group;
    private final Kind kind;
    private final String description;
    private final Set<String> extensions;
    private final long maxBytes;
    private final List<String> keywords;
    private final double min;
    private final double max;
    private final String unit;

    DataCategory(String label, Group group, Kind kind, String description, String extensions, int maxMegabytes,
                 String keywords, double min, double max, String unit) {
        this.label = label;
        this.group = group;
        this.kind = kind;
        this.description = description;
        this.extensions = Arrays.stream(extensions.split(",")).collect(Collectors.toUnmodifiableSet());
        this.maxBytes = maxMegabytes * 1024L * 1024L;
        this.keywords = keywords.isEmpty() ? List.of() : List.of(keywords.split(","));
        this.min = min;
        this.max = max;
        this.unit = unit;
    }

    public String getLabel() { return label; }
    public Group getGroup() { return group; }
    public Kind getKind() { return kind; }
    public String getDescription() { return description; }
    public Set<String> getExtensions() { return extensions; }
    public long getMaxBytes() { return maxBytes; }
    public List<String> getKeywords() { return keywords; }
    public double getMin() { return min; }
    public double getMax() { return max; }
    public String getUnit() { return unit; }

    public boolean isTabular() { return kind == Kind.TABULAR; }

    public boolean isStreamable() { return kind == Kind.VIDEO || kind == Kind.IMAGE; }

    public boolean accepts(double value) {
        return value >= min && value <= max;
    }

    /** Text shown under the section selector: what belongs here, accepted file types and the size limit. */
    public String getHint() {
        return description + " Accepted: " + String.join(", ", extensions.stream().sorted().toList())
                + ". Maximum " + (maxBytes / (1024 * 1024)) + " MB.";
    }

    /** For new uploads: the code must be one of the sections. */
    public static DataCategory parse(String code) {
        try {
            return valueOf(code == null ? "" : code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Please choose a valid data section.");
        }
    }

    /** For filters in the URL: an empty or unknown value means "no filter". */
    public static DataCategory parseOrNull(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** For stored files: accepts the section code or its label, and treats old free-text values as OTHER. */
    public static DataCategory fromStored(String value) {
        if (value == null || value.isBlank()) {
            return OTHER;
        }
        String trimmed = value.trim();
        for (DataCategory category : values()) {
            if (category.name().equalsIgnoreCase(trimmed) || category.label.equalsIgnoreCase(trimmed)) {
                return category;
            }
        }
        return OTHER;
    }

    /** The section that a device or simulator type of the IoT module writes to. */
    public static DataCategory forSensor(String sensorType) {
        return switch (sensorType == null ? "" : sensorType) {
            case "TEMPERATURE" -> TEMPERATURE;
            case "HUMIDITY" -> HUMIDITY;
            case "SOIL_MOISTURE" -> SOIL_MOISTURE;
            case "SMART_METER" -> ENERGY;
            case "VEHICLE_SPEED" -> VEHICLE_SPEED;
            case "HEART_RATE" -> HEART_RATE;
            default -> OTHER;
        };
    }
}