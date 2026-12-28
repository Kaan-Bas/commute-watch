package com.commutewatch.archive;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

import org.apache.commons.csv.*;

final class ArchiveCsv {
    record Stop(long id, long service, LocalDate date, String code, String name, OffsetDateTime arrival,
                OffsetDateTime departure, Integer delay, Boolean arrivalCancelled, Boolean departureCancelled,
                boolean cancelled) {}
    record Counts(long read, long selected) {}

    private static final Set<String> REQUIRED = Set.of("Service:RDT-ID", "Service:Date",
            "Service:Completely cancelled", "Stop:RDT-ID", "Stop:Station code", "Stop:Station name",
            "Stop:Arrival time", "Stop:Departure time", "Stop:Arrival delay", "Stop:Arrival cancelled",
            "Stop:Departure cancelled");

    static Counts read(Path path, LocalDate from, LocalDate to, Consumer<List<Stop>> save) {
        long read = 0, selected = 0;
        var format = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true)
                .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW).get();
        try (var raw = new BufferedInputStream(Files.newInputStream(path));
             var content = path.toString().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
             var reader = new BufferedReader(new InputStreamReader(content, StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != 0xfeff) reader.reset();
            try (var csv = format.parse(reader)) {
                if (!csv.getHeaderNames().containsAll(REQUIRED)) throw new IllegalArgumentException("Invalid archive header");
                var batch = new ArrayList<Stop>(1000);
                for (var row : csv) {
                    read++;
                    try {
                        if (!row.isConsistent()) throw new IllegalArgumentException();
                        var date = LocalDate.parse(row.get("Service:Date"));
                        if (from != null && date.isBefore(from) || to != null && date.isAfter(to)) continue;
                        batch.add(parse(row, date));
                    } catch (IllegalArgumentException | DateTimeException invalid) {
                        throw new IllegalArgumentException("Invalid train archive record " + read);
                    }
                    selected++;
                    if (batch.size() == 1000) {
                        save.accept(batch);
                        batch = new ArrayList<>(1000);
                    }
                }
                if (!batch.isEmpty()) save.accept(batch);
                if (read == 0) throw new IllegalArgumentException("Empty train archive");
                return new Counts(read, selected);
            }
        } catch (IOException | UncheckedIOException e) {
            throw new IllegalArgumentException("Unreadable train archive after " + read + " records");
        }
    }

    private static Stop parse(CSVRecord row, LocalDate date) {
        var code = row.get("Stop:Station code").strip().toUpperCase(Locale.ROOT);
        var name = row.get("Stop:Station name").strip();
        var arrival = time(row.get("Stop:Arrival time"));
        var departure = time(row.get("Stop:Departure time"));
        String delay = row.get("Stop:Arrival delay");
        var cancelled = flag(row.get("Service:Completely cancelled"));
        if (!code.matches("[A-Z0-9]{1,16}") || name.isEmpty() || arrival == null && departure == null
                || cancelled == null) throw new IllegalArgumentException();
        return new Stop(id(row.get("Stop:RDT-ID")), id(row.get("Service:RDT-ID")), date, code, name,
                arrival, departure, delay.isEmpty() ? null : Integer.valueOf(delay),
                flag(row.get("Stop:Arrival cancelled")), flag(row.get("Stop:Departure cancelled")), cancelled);
    }

    private static long id(String text) {
        long value = Long.parseLong(text);
        if (value <= 0) throw new IllegalArgumentException();
        return value;
    }

    private static OffsetDateTime time(String value) {
        return value.isEmpty() ? null : OffsetDateTime.parse(value);
    }

    private static Boolean flag(String value) {
        return switch (value) {
            case "" -> null;
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException();
        };
    }
}
