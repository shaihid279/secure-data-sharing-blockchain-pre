package com.securedata.sdshare.repository;

import com.securedata.sdshare.model.Device;
import com.securedata.sdshare.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    List<Device> findByOwnerOrderByCreatedAtDesc(User owner);

    Optional<Device> findByApiKeyHash(String apiKeyHash);
}