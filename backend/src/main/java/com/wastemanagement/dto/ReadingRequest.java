package com.wastemanagement.dto;

import com.wastemanagement.entity.GarbageStatus;
import com.wastemanagement.entity.LidStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public record ReadingRequest(
        @NotNull(message = "deviceId is required")
        @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "deviceId must be 1-64 chars of letters, digits, '_' or '-'")
        String deviceId,

        @PositiveOrZero(message = "handDistance must be >= 0")
        @DecimalMax(value = "1000", message = "handDistance must be <= 1000 cm")
        Double handDistance,

        @PositiveOrZero(message = "garbageDistance must be >= 0")
        @DecimalMax(value = "1000", message = "garbageDistance must be <= 1000 cm")
        Double garbageDistance,

        @NotNull(message = "garbagePercentage is required")
        @Min(value = 0, message = "garbagePercentage must be >= 0")
        @Max(value = 100, message = "garbagePercentage must be <= 100")
        Integer garbagePercentage,

        GarbageStatus garbageStatus,

        LidStatus lidStatus,

        Boolean wifiConnected
) {
}
