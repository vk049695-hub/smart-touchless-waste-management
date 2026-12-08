package com.wastemanagement.service;

import com.wastemanagement.entity.GarbageStatus;

public final class GarbageClassifier {

    private GarbageClassifier() {
    }

    public static GarbageStatus classify(int percentage) {
        if (percentage < 10) {
            return GarbageStatus.EMPTY;
        }
        if (percentage < 25) {
            return GarbageStatus.LOW;
        }
        if (percentage < 50) {
            return GarbageStatus.PARTIALLY_FILLED;
        }
        if (percentage < 75) {
            return GarbageStatus.HALF_FULL;
        }
        if (percentage < 90) {
            return GarbageStatus.ALMOST_FULL;
        }
        return GarbageStatus.FULL;
    }

    public static boolean isValidPercentage(int percentage) {
        return percentage >= 0 && percentage <= 100;
    }
}
