package com.wastemanagement.dto;

import java.time.Instant;

public record DeviceStatusResponse(
        String deviceId,
        String deviceName,
        String location,
        boolean online,
        boolean registered,
        Instant lastSeen,
        Long secondsSinceLastSeen,
        String backendStatus,
        Instant serverTime
) {
}
