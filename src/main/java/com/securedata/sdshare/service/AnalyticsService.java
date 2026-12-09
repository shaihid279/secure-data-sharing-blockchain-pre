package com.securedata.sdshare.service;

import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Prepares the data for the dashboard charts. */
@Service
public class AnalyticsService {

    /** Labels and values of one chart, in the text format read by charts.js. */
    public record Series(List<String> labels, List<Long> values) {

        public String labelsJoined() {
            return String.join("|", labels);
        }

        public String valuesJoined() {
            return values.stream().map(String::valueOf).collect(Collectors.joining(","));
        }

        public boolean isEmpty() {
            return values.stream().allMatch(v -> v == 0);
        }
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);

    private final ChainTransactionRepository txRepo;
    private final UserRepository userRepo;

    public AnalyticsService(ChainTransactionRepository txRepo, UserRepository userRepo) {
        this.txRepo = txRepo;
        this.userRepo = userRepo;
    }

    /** Events per day for the last {@code days} days (oldest first), counted from the given transactions. */
    public Series eventsPerDay(List<ChainTransaction> transactions, int days) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        Map<LocalDate, Long> counts = new LinkedHashMap<>();
        for (int i = days - 1; i >= 0; i--) {
            counts.put(today.minusDays(i), 0L);
        }
        for (ChainTransaction tx : transactions) {
            LocalDate day = Instant.ofEpochMilli(tx.getTimestampMillis()).atZone(zone).toLocalDate();
            counts.computeIfPresent(day, (k, v) -> v + 1);
        }
        return new Series(counts.keySet().stream().map(d -> d.format(DAY)).toList(), new ArrayList<>(counts.values()));
    }

    /** System-wide events per day, used by the administrator dashboard. */
    public Series systemEventsPerDay(int days) {
        long since = LocalDate.now().minusDays(days - 1L).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return eventsPerDay(txRepo.findByTimestampMillisGreaterThanEqual(since), days);
    }

    public Series filesByCategory(List<StoredFile> files) {
        Map<String, Long> counts = new TreeMap<>();
        for (StoredFile file : files) {
            counts.merge(file.getCategoryLabel(), 1L, Long::sum);
        }
        return new Series(new ArrayList<>(counts.keySet()), new ArrayList<>(counts.values()));
    }

    public Series eventsByType() {
        List<String> labels = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        for (TxType type : TxType.values()) {
            labels.add(type.getLabel());
            values.add(txRepo.countByType(type));
        }
        return new Series(labels, values);
    }

    public Series usersByRole() {
        return new Series(List.of("Data Owners", "Authorized Users", "Administrators"),
                List.of(userRepo.countByRole(Role.DATA_OWNER), userRepo.countByRole(Role.AUTHORIZED_USER),
                        userRepo.countByRole(Role.ADMIN)));
    }
}