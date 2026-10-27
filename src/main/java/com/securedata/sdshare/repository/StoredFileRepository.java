package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    List<StoredFile> findByOwnerOrderByUploadedAtDesc(User owner);

    List<StoredFile> findAllByOrderByUploadedAtDesc();

    long countByOwner(User owner);

    @Query("select coalesce(sum(f.sizeBytes), 0) from StoredFile f")
    long totalSizeBytes();
}