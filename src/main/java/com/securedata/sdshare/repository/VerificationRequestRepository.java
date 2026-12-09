package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.model.VerificationRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerificationRequestRepository extends JpaRepository<VerificationRequest, Long> {

    List<VerificationRequest> findByStatusOrderBySubmittedAtAsc(RequestStatus status);

    List<VerificationRequest> findByUserOrderBySubmittedAtDesc(User user);

    List<VerificationRequest> findTop20ByStatusNotOrderByReviewedAtDesc(RequestStatus status);

    boolean existsByUserAndStatus(User user, RequestStatus status);

    long countByStatus(RequestStatus status);
}