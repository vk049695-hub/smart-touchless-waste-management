package com.wastemanagement;

import com.wastemanagement.entity.GarbageStatus;
import com.wastemanagement.service.GarbageClassifier;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GarbageClassifierTest {

    @Test
    void classifiesBoundaryPercentages() {
        assertThat(GarbageClassifier.classify(0)).isEqualTo(GarbageStatus.EMPTY);
        assertThat(GarbageClassifier.classify(9)).isEqualTo(GarbageStatus.EMPTY);
        assertThat(GarbageClassifier.classify(10)).isEqualTo(GarbageStatus.LOW);
        assertThat(GarbageClassifier.classify(24)).isEqualTo(GarbageStatus.LOW);
        assertThat(GarbageClassifier.classify(25)).isEqualTo(GarbageStatus.PARTIALLY_FILLED);
        assertThat(GarbageClassifier.classify(49)).isEqualTo(GarbageStatus.PARTIALLY_FILLED);
        assertThat(GarbageClassifier.classify(50)).isEqualTo(GarbageStatus.HALF_FULL);
        assertThat(GarbageClassifier.classify(74)).isEqualTo(GarbageStatus.HALF_FULL);
        assertThat(GarbageClassifier.classify(75)).isEqualTo(GarbageStatus.ALMOST_FULL);
        assertThat(GarbageClassifier.classify(89)).isEqualTo(GarbageStatus.ALMOST_FULL);
        assertThat(GarbageClassifier.classify(90)).isEqualTo(GarbageStatus.FULL);
        assertThat(GarbageClassifier.classify(100)).isEqualTo(GarbageStatus.FULL);
    }

    @Test
    void validatesPercentageRange() {
        assertThat(GarbageClassifier.isValidPercentage(0)).isTrue();
        assertThat(GarbageClassifier.isValidPercentage(100)).isTrue();
        assertThat(GarbageClassifier.isValidPercentage(-1)).isFalse();
        assertThat(GarbageClassifier.isValidPercentage(101)).isFalse();
    }
}
