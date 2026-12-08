package com.wastemanagement.dto;

import com.wastemanagement.entity.GarbageStatus;
import com.wastemanagement.entity.LidStatus;
import com.wastemanagement.entity.WasteReading;

import java.time.Instant;

public record ReadingResponse(
        Long id,
        String deviceId,
        Double handDistance,
        Double garbageDistance,
        Integer garbagePercentage,
        GarbageStatus garbageStatus,
        LidStatus lidStatus,
        Instant recordedAt
) {
    public static ReadingResponse from(WasteReading r) {
        return new ReadingResponse(
                r.getId(),
                r.getDeviceId(),
                r.getHandDistance(),
                r.getGarbageDistance(),
                r.getGarbagePercentage(),
                r.getGarbageStatus(),
                r.getLidStatus(),
                r.getRecordedAt()
        );
    }
}
