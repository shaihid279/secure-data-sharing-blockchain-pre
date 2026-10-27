package com.securedata.sdshare.config;

import com.securedata.sdshare.service.AccessService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Periodically revokes grants whose expiry time has passed (the re-encryption key is deleted). */
@Configuration
@EnableScheduling
public class SchedulingConfig {

    private final AccessService access;

    public SchedulingConfig(AccessService access) {
        this.access = access;
    }

    @Scheduled(fixedDelayString = "${app.grants.expiry-check-ms:300000}", initialDelay = 60000)
    public void expireGrants() {
        access.expireDueGrants();
    }
}