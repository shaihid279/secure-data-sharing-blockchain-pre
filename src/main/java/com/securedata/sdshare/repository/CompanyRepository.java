package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Company;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CompanyRepository extends JpaRepository<Company, Long> {

    boolean existsByNameIgnoreCase(String name);

    List<Company> findAllByOrderByNameAsc();
}