package com.wastemanagement;

import com.wastemanagement.dto.ReadingRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReadingRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void acceptsValidReading() {
        ReadingRequest request = new ReadingRequest("ESP32-BIN-01", 15.5, 30.0, 42,
                null, null, true);
        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void rejectsPercentageAboveHundred() {
        ReadingRequest request = new ReadingRequest("ESP32-BIN-01", 15.5, 30.0, 120,
                null, null, true);
        Set<ConstraintViolation<ReadingRequest>> violations = validator.validate(request);
        assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("garbagePercentage"));
    }

    @Test
    void rejectsNegativeDistance() {
        ReadingRequest request = new ReadingRequest("ESP32-BIN-01", -5.0, 30.0, 42,
                null, null, true);
        Set<ConstraintViolation<ReadingRequest>> violations = validator.validate(request);
        assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("handDistance"));
    }

    @Test
    void rejectsMissingDeviceId() {
        ReadingRequest request = new ReadingRequest(null, 15.5, 30.0, 42, null, null, true);
        Set<ConstraintViolation<ReadingRequest>> violations = validator.validate(request);
        assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("deviceId"));
    }
}
