package com.securedata.sdshare.config;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import com.securedata.sdshare.service.BlockchainService;
import com.securedata.sdshare.service.UserService;

/** On first start: creates the genesis block and the default administrator account. */
@Component
public class DataInitializer implements CommandLineRunner {

    private final BlockchainService chain;
    private final UserService userService;
    private final UserRepository users;
    private final String adminEmail;
    private final String adminPassword;

    public DataInitializer(BlockchainService chain, UserService userService, UserRepository users,
                           @Value("${app.admin.email}") String adminEmail,
                           @Value("${app.admin.password}") String adminPassword) {
        this.chain = chain;
        this.userService = userService;
        this.users = users;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(String... args) {
        chain.ensureGenesis();
        if (!users.existsByEmailIgnoreCase(adminEmail)) {
            userService.createUser("System Administrator", adminEmail, "SecureShare", adminPassword, Role.ADMIN);
        }
    }
}