package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Notification;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findTop50ByUserOrderByCreatedAtDesc(User user);

    long countByUserIdAndSeenFalse(Long userId);

    @Modifying
    @Query("update Notification n set n.seen = true where n.user = :user and n.seen = false")
    void markAllSeen(@Param("user") User user);
}