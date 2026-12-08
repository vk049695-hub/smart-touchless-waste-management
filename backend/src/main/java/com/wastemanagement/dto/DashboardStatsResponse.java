package com.wastemanagement.dto;

public record DashboardStatsResponse(
        String deviceId,
        ReadingResponse latestReading,
        DeviceStatusResponse device,
        long totalReadings,
        long readingsLast24h,
        int maxPercentageLast24h,
        double averagePercentageLast24h
) {
}
