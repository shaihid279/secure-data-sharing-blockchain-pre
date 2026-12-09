package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.OwnerBlock;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OwnerBlockRepository extends JpaRepository<OwnerBlock, Long> {

    boolean existsByOwnerAndBlockedUser(User owner, User blockedUser);

    List<OwnerBlock> findByOwnerOrderByCreatedAtDesc(User owner);

    List<OwnerBlock> findByBlockedUser(User blockedUser);

    long countByOwner(User owner);

    void deleteByOwnerAndBlockedUser(User owner, User blockedUser);
}