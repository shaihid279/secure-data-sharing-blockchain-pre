package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.KeyVault;
import com.securedata.sdshare.crypto.PreCrypto;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;
import java.util.List;

@Service
public class UserService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final BlockchainService chain;

    public UserService(UserRepository users, PasswordEncoder encoder, BlockchainService chain) {
        this.users = users;
        this.encoder = encoder;
        this.chain = chain;
    }

    /** Public self-registration: administrators cannot be created through this path. */
    public User register(String fullName, String email, String organization, String rawPassword, Role role) {
        if (role != Role.DATA_OWNER && role != Role.AUTHORIZED_USER) {
            throw new IllegalArgumentException("Please choose a valid account type.");
        }
        return createUser(fullName, email, organization, rawPassword, role);
    }

    public User createUser(String fullName, String email, String organization, String rawPassword, Role role) {
        String normalized = email.trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(normalized)) {
            throw new IllegalArgumentException("An account with this e-mail address already exists.");
        }
        PreCrypto.PreKeyPair keys = PreCrypto.generateKeyPair();
        User user = new User();
        user.setFullName(fullName.trim());
        user.setEmail(normalized);
        user.setOrganization(organization == null || organization.isBlank() ? null : organization.trim());
        user.setRole(role);
        user.setPasswordHash(encoder.encode(rawPassword));
        user.setPublicKeyHex(PreCrypto.toHex(keys.publicKey()));
        user.setWrappedSecret(KeyVault.wrap(keys.secret(), rawPassword.toCharArray()));
        user = users.save(user);
        chain.record(TxType.USER_REGISTERED, null, user.getId(), user.getEmail(), null,
                "Account created with role " + role.getLabel() + "; PRE public key registered");
        return user;
    }

    public User get(Long id) {
        return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
    }

    /** Loads the signed-in user and rejects accounts that an administrator disabled during the session. */
    public User requireActive(Long id) {
        User user = get(id);
        if (!user.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account has been disabled.");
        }
        return user;
    }

    public BigInteger unwrapSecret(Long userId, String password) {
        return KeyVault.unwrap(get(userId).getWrappedSecret(), password.toCharArray());
    }

    public User findActiveRecipient(String email) {
        return users.findByEmailIgnoreCase(email == null ? "" : email.trim())
                .filter(u -> u.getRole() == Role.AUTHORIZED_USER && u.isEnabled())
                .orElseThrow(() -> new IllegalArgumentException("No active authorized user found with that e-mail address."));
    }

    public List<User> recipients() {
        return users.findByRoleAndEnabledTrueOrderByFullNameAsc(Role.AUTHORIZED_USER);
    }

    public List<User> all() {
        return users.findAllByOrderByCreatedAtDesc();
    }

    public void setEnabled(Long targetId, boolean enabled, User admin) {
        User target = get(targetId);
        if (target.getId().equals(admin.getId())) {
            throw new IllegalArgumentException("You cannot change the status of your own account.");
        }
        target.setEnabled(enabled);
        users.save(target);
        chain.record(TxType.USER_STATUS_CHANGED, null, admin.getId(), admin.getEmail(), target.getEmail(),
                "Account " + (enabled ? "enabled" : "disabled") + " by administrator");
    }
}