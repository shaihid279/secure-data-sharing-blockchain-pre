package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Company;
import com.securedata.sdshare.model.CompanyRole;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByRoleAndEnabledTrueOrderByFullNameAsc(Role role);

    List<User> findByRoleNotAndEnabledTrueOrderByFullNameAsc(Role role);

    List<User> findByVerifiedTrueOrderByVerifiedAtDesc();

    List<User> findAllByOrderByCreatedAtDesc();

    long countByRole(Role role);

    Optional<User> findFirstByCompanyAndCompanyRoleAndEnabledTrue(Company company, CompanyRole role);

    List<User> findByCompanyAndCompanyRoleOrderByFullNameAsc(Company company, CompanyRole role);

    long countByCompanyAndCompanyRole(Company company, CompanyRole role);
}