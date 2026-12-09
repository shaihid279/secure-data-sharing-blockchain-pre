package com.securedata.sdshare.service;

import com.securedata.sdshare.model.DataCategory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks that an uploaded file really belongs to the section the user selected.
 *
 * - File type: the extension must be allowed for the section, and for documents, images and videos the
 *   first bytes of the file (its signature) must match the extension.
 * - Sensor data: the column names (or JSON keys) are compared with the keywords of every section, and the
 *   numeric values are compared with the plausible range of the selected section. A file with a column
 *   "speed_kmph" is therefore refused in "Temperature Data" with a message that names the right section.
 */
@Service
public class DataValidator {

    /** How many bytes of the file are inspected. */
    public static final int PREFIX_BYTES = 256 * 1024;

    public record Result(boolean ok, String message) {
        static Result accepted() {
            return new Result(true, "OK");
        }

        static Result rejected(String message) {
            return new Result(false, message);
        }
    }

    private record Column(String name, List<Double> values) {
        double min() {
            return values.stream().mapToDouble(Double::doubleValue).min().orElse(0);
        }

        double max() {
            return values.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        }

        double fractionIn(DataCategory category) {
            return values.isEmpty() ? 0 : values.stream().filter(category::accepts).count() / (double) values.size();
        }
    }

    private static final Set<String> IGNORED_COLUMN_WORDS = Set.of(
            "id", "time", "timestamp", "date", "datetime", "battery", "signal", "rssi", "dbm", "index", "seq",
            "serial", "status", "count", "sequence", "no", "unit");
    private static final Pattern NUMBER = Pattern.compile("^[+-]?\\d+(\\.\\d+)?([eE][+-]?\\d+)?$");
    private static final Pattern JSON_NUMBER_FIELD =
            Pattern.compile("\"([^\"\\\\]{1,40})\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)");

    public Result validate(String fileName, long size, byte[] prefix, DataCategory chosen) {
        String extension = extensionOf(fileName);
        if (size <= 0) {
            return Result.rejected("The selected file is empty.");
        }
        if (!allExtensions().contains(extension)) {
            return Result.rejected("Files of type ." + extension + " are not supported. Supported types: "
                    + String.join(", ", allExtensions()) + ".");
        }
        if (size > chosen.getMaxBytes()) {
            return Result.rejected("The file is " + megabytes(size) + " MB, but the limit for '" + chosen.getLabel()
                    + "' is " + chosen.getMaxBytes() / (1024 * 1024) + " MB.");
        }
        if (!chosen.getExtensions().contains(extension)) {
            return Result.rejected(wrongSectionByType(fileName, extension, chosen));
        }
        if (chosen.getKind() != DataCategory.Kind.TABULAR && chosen.getKind() != DataCategory.Kind.ANY
                && !signatureMatches(extension, prefix)) {
            return Result.rejected("The content of '" + fileName + "' is not a valid ." + extension
                    + " file. It may be damaged or may have been renamed from another type.");
        }
        if (chosen.isTabular()) {
            return validateReadings(fileName, extension, size, prefix, chosen);
        }
        return Result.accepted();
    }

    // ---------------------------------------------------------------- file type

    private static String wrongSectionByType(String fileName, String extension, DataCategory chosen) {
        List<DataCategory> owners = Arrays.stream(DataCategory.values())
                .filter(c -> c.getKind() != DataCategory.Kind.TABULAR && c.getKind() != DataCategory.Kind.ANY
                        && c.getExtensions().contains(extension))
                .toList();
        if (!owners.isEmpty()) {
            return "Wrong section: '" + fileName + "' is a ." + extension + " file, which belongs to '"
                    + owners.get(0).getLabel() + "'. Please upload it there instead of '" + chosen.getLabel() + "'.";
        }
        return "Wrong section: ." + extension + " files are not accepted in '" + chosen.getLabel()
                + "' (accepted: " + String.join(", ", new TreeSet<>(chosen.getExtensions())) + "). "
                + "Files of this type can only be stored under 'Other Data'.";
    }

    private static boolean signatureMatches(String extension, byte[] p) {
        return switch (extension) {
            case "pdf" -> startsWith(p, "%PDF");
            case "docx", "xlsx" -> p.length >= 4 && p[0] == 'P' && p[1] == 'K';
            case "png" -> p.length >= 8 && (p[0] & 0xFF) == 0x89 && p[1] == 'P' && p[2] == 'N' && p[3] == 'G';
            case "jpg", "jpeg" -> p.length >= 3 && (p[0] & 0xFF) == 0xFF && (p[1] & 0xFF) == 0xD8 && (p[2] & 0xFF) == 0xFF;
            case "mp4", "mov", "m4v" -> p.length >= 12
                    && Set.of("ftyp", "moov", "mdat", "wide", "free", "skip").contains(ascii(p, 4, 4));
            case "webm", "mkv" -> p.length >= 4 && (p[0] & 0xFF) == 0x1A && (p[1] & 0xFF) == 0x45
                    && (p[2] & 0xFF) == 0xDF && (p[3] & 0xFF) == 0xA3;
            case "avi" -> startsWith(p, "RIFF") && ascii(p, 8, 4).equals("AVI ");
            default -> true;
        };
    }

    // ---------------------------------------------------------------- readings (CSV, TXT, JSON)

    private Result validateReadings(String fileName, String extension, long size, byte[] prefix, DataCategory chosen) {
        for (byte b : prefix) {
            if (b == 0) {
                return Result.rejected("'" + fileName + "' is not a text file, so it cannot hold " + chosen.getLabel() + ".");
            }
        }
        String text = new String(prefix, StandardCharsets.UTF_8);
        boolean complete = size <= prefix.length;

        Map<String, List<Double>> raw;
        if (extension.equals("json")) {
            String trimmed = text.strip();
            if (trimmed.isEmpty() || (trimmed.charAt(0) != '{' && trimmed.charAt(0) != '[')) {
                return Result.rejected("'" + fileName + "' is not valid JSON (it must start with { or [).");
            }
            if (complete && trimmed.charAt(trimmed.length() - 1) != '}' && trimmed.charAt(trimmed.length() - 1) != ']') {
                return Result.rejected("'" + fileName + "' is not valid JSON (it does not end with } or ]).");
            }
            raw = jsonColumns(text);
        } else {
            raw = delimitedColumns(text, complete);
            if (raw == null) {
                return Result.rejected("'" + fileName + "' needs a header line and at least one row of readings.");
            }
        }

        List<Column> measures = new ArrayList<>();
        for (Map.Entry<String, List<Double>> entry : raw.entrySet()) {
            if (!isIgnored(entry.getKey()) && entry.getValue().size() >= 2) {
                measures.add(new Column(entry.getKey(), entry.getValue()));
            }
        }
        if (measures.isEmpty()) {
            return Result.rejected("No numeric readings were found in '" + fileName + "'. A file for '"
                    + chosen.getLabel() + "' needs a column of numeric measurements (" + chosen.getUnit() + ").");
        }

        Map<DataCategory, Column> hits = new LinkedHashMap<>();
        for (DataCategory category : DataCategory.values()) {
            if (!category.isTabular()) {
                continue;
            }
            for (Column column : measures) {
                if (nameMatches(column.name(), category)) {
                    hits.putIfAbsent(category, column);
                }
            }
        }

        if (hits.containsKey(chosen)) {
            Column column = hits.get(chosen);
            if (column.fractionIn(chosen) < 0.95) {
                return Result.rejected("Column '" + column.name() + "' contains values from " + number(column.min())
                        + " to " + number(column.max()) + ", but values for '" + chosen.getLabel() + "' must be between "
                        + number(chosen.getMin()) + " and " + number(chosen.getMax()) + ". This does not look like "
                        + chosen.getLabel().toLowerCase(Locale.ROOT) + ".");
            }
            return Result.accepted();
        }
        if (!hits.isEmpty()) {
            Map.Entry<DataCategory, Column> other = hits.entrySet().iterator().next();
            return Result.rejected("Wrong section: the column '" + other.getValue().name() + "' shows that '" + fileName
                    + "' contains " + other.getKey().getLabel() + ". Please upload it under '" + other.getKey().getLabel()
                    + "', not under '" + chosen.getLabel() + "'.");
        }

        // No column name was recognised: judge by the value range only.
        if (measures.stream().anyMatch(c -> c.fractionIn(chosen) >= 0.95)) {
            return Result.accepted();
        }
        Column widest = measures.get(0);
        List<String> suggestions = Arrays.stream(DataCategory.values())
                .filter(DataCategory::isTabular)
                .filter(c -> c != chosen && measures.stream().anyMatch(m -> m.fractionIn(c) >= 0.95))
                .sorted(Comparator.comparingDouble(c -> c.getMax() - c.getMin()))
                .limit(2).map(DataCategory::getLabel).toList();
        return Result.rejected("The values in '" + fileName + "' range from " + number(widest.min()) + " to "
                + number(widest.max()) + ", which does not fit '" + chosen.getLabel() + "' (expected "
                + number(chosen.getMin()) + " to " + number(chosen.getMax()) + ")."
                + (suggestions.isEmpty() ? "" : " This data may belong to: " + String.join(" or ", suggestions) + "."));
    }

    private static Map<String, List<Double>> delimitedColumns(String text, boolean complete) {
        List<String> rows = new ArrayList<>();
        for (String line : text.split("\\r?\\n")) {
            if (!line.isBlank()) {
                rows.add(line);
            }
        }
        if (!complete && rows.size() > 1) {
            rows.remove(rows.size() - 1); // the last line of a partial read may be cut in the middle
        }
        if (rows.size() < 2) {
            return null;
        }
        char delimiter = detectDelimiter(rows.get(0));
        List<String> first = split(rows.get(0), delimiter);
        boolean hasHeader = first.stream().filter(DataValidator::isNumber).count() * 2 < first.size();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < first.size(); i++) {
            names.add(hasHeader && !first.get(i).isBlank() ? first.get(i) : "column " + (i + 1));
        }
        Map<String, List<Double>> columns = new LinkedHashMap<>();
        Map<String, Integer> filled = new LinkedHashMap<>();
        names.forEach(n -> {
            columns.put(n, new ArrayList<>());
            filled.put(n, 0);
        });
        for (int r = hasHeader ? 1 : 0; r < rows.size(); r++) {
            List<String> cells = split(rows.get(r), delimiter);
            for (int c = 0; c < names.size() && c < cells.size(); c++) {
                String cell = cells.get(c);
                if (cell.isEmpty()) {
                    continue;
                }
                filled.merge(names.get(c), 1, Integer::sum);
                if (isNumber(cell)) {
                    columns.get(names.get(c)).add(Double.parseDouble(cell));
                }
            }
        }
        // keep only columns where almost every filled cell is a number
        columns.entrySet().removeIf(e -> filled.get(e.getKey()) == 0
                || e.getValue().size() < 0.8 * filled.get(e.getKey()));
        return columns;
    }

    private static Map<String, List<Double>> jsonColumns(String text) {
        Map<String, List<Double>> columns = new LinkedHashMap<>();
        Matcher matcher = JSON_NUMBER_FIELD.matcher(text);
        while (matcher.find()) {
            columns.computeIfAbsent(matcher.group(1), k -> new ArrayList<>()).add(Double.parseDouble(matcher.group(2)));
        }
        return columns;
    }

    private static char detectDelimiter(String header) {
        int commas = count(header, ',');
        int semicolons = count(header, ';');
        int tabs = count(header, '\t');
        if (tabs > commas && tabs >= semicolons) {
            return '\t';
        }
        return semicolons > commas ? ';' : ',';
    }

    private static List<String> split(String line, char delimiter) {
        List<String> cells = new ArrayList<>();
        for (String cell : line.split(Pattern.quote(String.valueOf(delimiter)), -1)) {
            cells.add(cell.strip().replaceAll("^\"|\"$", "").strip());
        }
        return cells;
    }

    private static boolean isIgnored(String columnName) {
        for (String token : tokens(columnName)) {
            if (IGNORED_COLUMN_WORDS.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean nameMatches(String columnName, DataCategory category) {
        List<String> tokens = tokens(columnName);
        for (String keyword : category.getKeywords()) {
            boolean exact = keyword.endsWith("=");
            String word = exact ? keyword.substring(0, keyword.length() - 1) : keyword;
            for (String token : tokens) {
                if (exact ? token.equals(word) : token.startsWith(word)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> tokens(String name) {
        return Arrays.stream(name.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")).filter(t -> !t.isEmpty()).toList();
    }

    // ---------------------------------------------------------------- helpers

    private static Set<String> allExtensions() {
        Set<String> all = new TreeSet<>();
        for (DataCategory category : DataCategory.values()) {
            all.addAll(category.getExtensions());
        }
        return all;
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isNumber(String value) {
        return NUMBER.matcher(value).matches();
    }

    private static boolean startsWith(byte[] data, String prefix) {
        return data.length >= prefix.length() && ascii(data, 0, prefix.length()).equals(prefix);
    }

    private static String ascii(byte[] data, int offset, int length) {
        if (data.length < offset + length) {
            return "";
        }
        return new String(data, offset, length, StandardCharsets.ISO_8859_1);
    }

    private static int count(String text, char c) {
        return (int) text.chars().filter(ch -> ch == c).count();
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ENGLISH, "%.1f", value);
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ENGLISH, "%.1f", bytes / (1024.0 * 1024.0));
    }
}