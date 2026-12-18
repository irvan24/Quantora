package com.quantora.backend.economy;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

final class SdmxCsv {
    private static final Set<String> NUMERIC = Set.of("A", "B", "D", "E", "I", "P");
    private static final Set<String> MISSING = Set.of("H", "L", "M", "O", "Q");
    private static final Pattern FIELD = Pattern.compile("\\G(?:\"((?:[^\"]|\"\")*)\"|([^\",\\r\\n]*))(,|\\r\\n|\\n|\\z)");
    private static final Pattern QUARTER = Pattern.compile("([0-9]{4})-Q([1-4])");
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

    private SdmxCsv() {}

    static List<EconomicSeries.Point> parse(String text, EconomicSeries series, LocalDate from,
                                            LocalDate to, Instant retrievedAt) throws IOException {
        var rows = records(text.startsWith("\uFEFF") ? text.substring(1) : text);
        if (rows.size() < 2) throw new IOException("Empty SDMX response");
        var header = new HashMap<String, Integer>();
        var columns = rows.getFirst();
        for (int i = 0; i < columns.size(); i++) {
            if (header.put(columns.get(i), i) != null) throw new IOException("Duplicate SDMX header");
        }
        var required = new ArrayList<>(series.dimensions());
        required.addAll(List.of("STRUCTURE", "STRUCTURE_ID", "ACTION", "TIME_PERIOD", "OBS_VALUE", "OBS_STATUS", "UNIT_MULT"));
        if (!header.keySet().containsAll(required)) throw new IOException("Unexpected SDMX columns");
        String expectedStructure = series.dataset().replace(',', ':') + "(" + series.version() + ")";
        var expectedKey = Arrays.asList(series.key().split("\\.", -1));
        var points = new TreeMap<LocalDate, EconomicSeries.Point>();
        for (var row : rows.subList(1, rows.size())) {
            if (row.size() != columns.size()) throw new IOException("Invalid SDMX row length");
            if (!expectedStructure.equals(row.get(header.get("STRUCTURE_ID")))) {
                throw new IOException("SDMX dataset or version mismatch");
            }
            var key = series.dimensions().stream().map(field -> row.get(header.get(field))).toList();
            if (!key.equals(expectedKey) || !"DATAFLOW".equals(row.get(header.get("STRUCTURE")))
                    || !"I".equals(row.get(header.get("ACTION")))) {
                throw new IOException("Unexpected SDMX series or action");
            }
            Integer confidentialityColumn = header.get("CONF_STATUS");
            if (confidentialityColumn != null && !Set.of("", "F").contains(row.get(confidentialityColumn))) {
                throw new IOException("Non-public SDMX observation");
            }
            String multiplier = row.get(header.get("UNIT_MULT"));
            if (!multiplier.isEmpty() && !"0".equals(multiplier)) throw new IOException("Unexpected SDMX multiplier");
            LocalDate period = period(row.get(header.get("TIME_PERIOD")), series.monthsPerPeriod());
            if (period.isBefore(from) || period.isAfter(to)) throw new IOException("SDMX period outside request");
            String status = row.get(header.get("OBS_STATUS"));
            String rawValue = row.get(header.get("OBS_VALUE"));
            BigDecimal value = null;
            if (rawValue.isEmpty()) {
                if (!status.isEmpty() && !MISSING.contains(status)) throw new IOException("Inconsistent missing SDMX status");
            } else {
                if (!status.isEmpty() && !NUMERIC.contains(status)) throw new IOException("Unsupported numeric SDMX status");
                try {
                    if (!rawValue.matches("[+-]?[0-9]{1,15}(?:\\.[0-9]{1,15})?")) throw new NumberFormatException();
                    value = new BigDecimal(rawValue);
                } catch (NumberFormatException ex) {
                    throw new IOException("Invalid SDMX decimal", ex);
                }
            }
            var point = new EconomicSeries.Point(period, value, status.isEmpty() ? null : status, retrievedAt, null);
            if (points.put(period, point) != null) throw new IOException("Duplicate SDMX period");
        }
        if (points.values().stream().noneMatch(point -> point.value() != null)) {
            throw new IOException("SDMX window contains no numeric observations");
        }
        return List.copyOf(points.values());
    }

    private static LocalDate period(String value, int months) throws IOException {
        var quarter = QUARTER.matcher(value);
        if (months == 3 && quarter.matches()) {
            return LocalDate.of(Integer.parseInt(quarter.group(1)), 1 + 3 * (Integer.parseInt(quarter.group(2)) - 1), 1);
        }
        if (months == 12 && value.matches("[0-9]{4}")) return LocalDate.of(Integer.parseInt(value), 1, 1);
        if (months == 1 && MONTH.matcher(value).matches()) return YearMonth.parse(value).atDay(1);
        throw new IOException("Unexpected SDMX period frequency");
    }

    private static List<List<String>> records(String text) throws IOException {
        var records = new ArrayList<List<String>>();
        var record = new ArrayList<String>();
        var matcher = FIELD.matcher(text);
        int offset = 0;
        while (offset < text.length() && matcher.find() && matcher.start() == offset) {
            String quoted = matcher.group(1);
            record.add(quoted == null ? matcher.group(2) : quoted.replace("\"\"", "\""));
            offset = matcher.end();
            if (!matcher.group(3).equals(",")) {
                records.add(record);
                record = new ArrayList<>();
            }
        }
        if (offset != text.length()) throw new IOException("Malformed SDMX CSV");
        if (!record.isEmpty()) {
            record.add("");
            records.add(record);
        }
        return records;
    }
}
