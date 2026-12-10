package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.HashUtil;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Small formatting helpers available in templates as @fmt. */
@Component("fmt")
public class Formatters {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss", Locale.ENGLISH)
                    .withZone(ZoneId.systemDefault());

    public String time(long epochMillis) {
        return TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    public String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.ENGLISH, "%.1f KB", kb);
        }
        return String.format(Locale.ENGLISH, "%.2f MB", kb / 1024.0);
    }

    /** Short, human-readable fingerprint of a public key, e.g. "3FA9 01BC 77D2 E410". */
    public String fingerprint(String hex) {
        String h = HashUtil.sha256Hex(hex).substring(0, 16).toUpperCase(Locale.ROOT);
        return h.replaceAll("(.{4})(?=.)", "$1 ");
    }

    /** The number part of {@link #size(long)}, for example "13.7". */
    public String sizeNumber(long bytes) {
        String text = size(bytes);
        return text.substring(0, text.lastIndexOf(' '));
    }

    /** The unit part of {@link #size(long)}, for example "KB". */
    public String sizeUnit(long bytes) {
        String text = size(bytes);
        return text.substring(text.lastIndexOf(' ') + 1);
    }

    public String shortHash(String hash) {
        if (hash == null || hash.length() <= 16) {
            return hash;
        }
        return hash.substring(0, 8) + "…" + hash.substring(hash.length() - 6);
    }
}