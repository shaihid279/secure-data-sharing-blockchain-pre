package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.AccessGrant;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AccessGrantRepository extends JpaRepository<AccessGrant, Long> {

    Optional<AccessGrant> findByFileAndRecipient(StoredFile file, User recipient);

    List<AccessGrant> findByFileOrderByCreatedAtDesc(StoredFile file);

    List<AccessGrant> findByRecipientAndActiveTrueOrderByCreatedAtDesc(User recipient);

    long countByFileOwnerAndActiveTrue(User owner);

    long countByRecipientAndActiveTrue(User recipient);

    long countByActiveTrue();

    List<AccessGrant> findByActiveTrueAndExpiresAtBefore(LocalDateTime time);

    void deleteByFile(StoredFile file);
}