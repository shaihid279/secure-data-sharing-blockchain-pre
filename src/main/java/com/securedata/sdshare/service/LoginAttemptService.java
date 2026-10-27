package com.securedata.sdshare.service;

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
    private final int maxAttempts;
    private final long lockMillis;

    public LoginAttemptService(UserRepository users,
                               @Value("${app.security.max-failed-attempts:5}") int maxAttempts,
                               @Value("${app.security.lock-minutes:15}") int lockMinutes) {
        this.users = users;
        this.maxAttempts = maxAttempts;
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