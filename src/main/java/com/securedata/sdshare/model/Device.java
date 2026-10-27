package com.securedata.sdshare.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** An IoT device that sends readings to the platform with an API key. Only a hash of the key is stored. */
@Entity
@Table(name = "devices")
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 30)
    private String sensorType;

    @Column(nullable = false, length = 64, unique = true)
    private String apiKeyHash;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime lastSeenAt;

    @Column(nullable = false)
    private long readingsCount;

    @Column(nullable = false)
    private long filesCreated;

    public Long getId() { return id; }
    public User getOwner() { return owner; }
    public void setOwner(User owner) { this.owner = owner; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSensorType() { return sensorType; }
    public void setSensorType(String sensorType) { this.sensorType = sensorType; }
    public String getApiKeyHash() { return apiKeyHash; }
    public void setApiKeyHash(String apiKeyHash) { this.apiKeyHash = apiKeyHash; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(LocalDateTime lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public long getReadingsCount() { return readingsCount; }
    public void setReadingsCount(long readingsCount) { this.readingsCount = readingsCount; }
    public long getFilesCreated() { return filesCreated; }
    public void setFilesCreated(long filesCreated) { this.filesCreated = filesCreated; }
}