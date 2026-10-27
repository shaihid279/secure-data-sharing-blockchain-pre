package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByRoleAndEnabledTrueOrderByFullNameAsc(Role role);

    List<User> findAllByOrderByCreatedAtDesc();

    long countByRole(Role role);
}