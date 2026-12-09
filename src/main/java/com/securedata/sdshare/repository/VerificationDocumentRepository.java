package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.VerificationDocument;
import com.securedata.sdshare.model.VerificationRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerificationDocumentRepository extends JpaRepository<VerificationDocument, Long> {

    List<VerificationDocument> findByRequestOrderByIdAsc(VerificationRequest request);
}