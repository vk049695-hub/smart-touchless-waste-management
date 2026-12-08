package com.wastemanagement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "waste_readings", indexes = {
        @Index(name = "idx_readings_device_time", columnList = "device_id, recorded_at")
})
public class WasteReading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    @Column(name = "hand_distance")
    private Double handDistance;

    @Column(name = "garbage_distance")
    private Double garbageDistance;

    @Column(name = "garbage_percentage", nullable = false)
    private Integer garbagePercentage;

    @Enumerated(EnumType.STRING)
    @Column(name = "garbage_status", nullable = false, length = 32)
    private GarbageStatus garbageStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "lid_status", nullable = false, length = 16)
    private LidStatus lidStatus;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public Double getHandDistance() {
        return handDistance;
    }

    public void setHandDistance(Double handDistance) {
        this.handDistance = handDistance;
    }

    public Double getGarbageDistance() {
        return garbageDistance;
    }

    public void setGarbageDistance(Double garbageDistance) {
        this.garbageDistance = garbageDistance;
    }

    public Integer getGarbagePercentage() {
        return garbagePercentage;
    }

    public void setGarbagePercentage(Integer garbagePercentage) {
        this.garbagePercentage = garbagePercentage;
    }

    public GarbageStatus getGarbageStatus() {
        return garbageStatus;
    }

    public void setGarbageStatus(GarbageStatus garbageStatus) {
        this.garbageStatus = garbageStatus;
    }

    public LidStatus getLidStatus() {
        return lidStatus;
    }

    public void setLidStatus(LidStatus lidStatus) {
        this.lidStatus = lidStatus;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }
}
