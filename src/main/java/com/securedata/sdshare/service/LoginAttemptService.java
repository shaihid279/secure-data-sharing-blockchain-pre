package com.securedata.sdshare.service;

import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Brute-force protection: temporarily locks an account after repeated wrong passwords. */
@Service
public class LoginAttemptService {

    private final UserRepository users;
    private final SecurityAlertService alerts;
    private final NotificationService notifications;
    private final int maxAttempts;
    private final int lockMinutes;
    private final long lockMillis;

    public LoginAttemptService(UserRepository users, SecurityAlertService alerts, NotificationService notifications,
                               @Value("${app.security.max-failed-attempts:5}") int maxAttempts,
                               @Value("${app.security.lock-minutes:15}") int lockMinutes) {
        this.users = users;
        this.alerts = alerts;
        this.notifications = notifications;
        this.maxAttempts = maxAttempts;
        this.lockMinutes = lockMinutes;
        this.lockMillis = lockMinutes * 60_000L;
    }

    @EventListener
    @Transactional
    public void onBadCredentials(AuthenticationFailureBadCredentialsEvent event) {
        users.findByEmailIgnoreCase(event.getAuthentication().getName()).ifPresent(user -> {
            int attempts = user.getFailedAttempts() + 1;
            user.setFailedAttempts(attempts);
            if (attempts >= maxAttempts) {
                user.setLockUntilMillis(System.currentTimeMillis() + lockMillis);
                user.setFailedAttempts(0);
                alerts.record(null, AlertType.ACCOUNT_LOCKED, Severity.CRITICAL, user.getEmail(), user.getId(),
                        "Account locked for " + lockMinutes + " minutes after " + maxAttempts
                                + " failed sign-in attempts");
                notifications.notify(user, "Your account was locked for " + lockMinutes
                                + " minutes after repeated failed sign-in attempts. Check Security Alerts for the source.",
                        "/security");
            }
            users.save(user);
        });
    }

    @Transactional
    public void reset(Long userId) {
        users.findById(userId).ifPresent((User user) -> {
            if (user.getFailedAttempts() != 0 || user.getLockUntilMillis() != 0) {
                user.setFailedAttempts(0);
                user.setLockUntilMillis(0);
                users.save(user);
            }
        });
    }
}