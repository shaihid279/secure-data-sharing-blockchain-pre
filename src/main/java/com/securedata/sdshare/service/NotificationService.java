package com.securedata.sdshare.service;

import com.securedata.sdshare.model.Notification;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** In-app notifications (the bell icon). */
@Service
public class NotificationService {

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public void notify(User user, String message, String link) {
        repository.save(new Notification(user, message, link));
    }

    public long unreadCount(Long userId) {
        return repository.countByUserIdAndSeenFalse(userId);
    }

    public List<Notification> latest(User user) {
        return repository.findTop50ByUserOrderByCreatedAtDesc(user);
    }

    @Transactional
    public void markAllRead(User user) {
        repository.markAllSeen(user);
    }
}