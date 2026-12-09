package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.SecurityAlert;
import com.securedata.sdshare.model.Severity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface SecurityAlertRepository extends JpaRepository<SecurityAlert, Long> {

    List<SecurityAlert> findAllByOrderByIdDesc(Pageable pageable);

    List<SecurityAlert> findByOwnerUserIdOrderByIdDesc(Long ownerUserId, Pageable pageable);

    long countByCreatedAtAfterAndSeverityIn(LocalDateTime since, Collection<Severity> severities);

    long countByOwnerUserIdAndCreatedAtAfterAndSeverityIn(Long ownerUserId, LocalDateTime since,
                                                          Collection<Severity> severities);

    boolean existsByOwnerUserIdAndTypeAndIpAddress(Long ownerUserId, AlertType type, String ipAddress);

    long countByOwnerUserIdAndType(Long ownerUserId, AlertType type);
}