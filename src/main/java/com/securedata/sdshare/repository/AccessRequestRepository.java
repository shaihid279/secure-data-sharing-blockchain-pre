package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.AccessRequest;
import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccessRequestRepository extends JpaRepository<AccessRequest, Long> {

    List<AccessRequest> findByFileOwnerAndStatusOrderByCreatedAtDesc(User owner, RequestStatus status);

    List<AccessRequest> findByRequesterAndStatus(User requester, RequestStatus status);

    List<AccessRequest> findByRequesterAndFileOwnerAndStatus(User requester, User owner, RequestStatus status);

    boolean existsByFileAndRequesterAndStatus(StoredFile file, User requester, RequestStatus status);

    long countByFileOwnerAndStatus(User owner, RequestStatus status);

    long countByRequesterAndStatus(User requester, RequestStatus status);

    long countByRequesterAndFileOwnerAndStatusNot(User requester, User owner, RequestStatus status);

    void deleteByFile(StoredFile file);
}