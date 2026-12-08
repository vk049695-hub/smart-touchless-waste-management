package com.wastemanagement.controller;

import com.wastemanagement.dto.ReadingRequest;
import com.wastemanagement.dto.ReadingResponse;
import com.wastemanagement.service.ReadingService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/readings")
public class ReadingController {

    private final ReadingService readingService;
    private final String defaultDeviceId;

    public ReadingController(ReadingService readingService,
                             @Value("${app.default-device-id:ESP32-BIN-01}") String defaultDeviceId) {
        this.readingService = readingService;
        this.defaultDeviceId = defaultDeviceId;
    }

    @PostMapping
    public ResponseEntity<ReadingResponse> create(@Valid @RequestBody ReadingRequest request) {
        ReadingResponse saved = readingService.ingest(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/latest")
    public ReadingResponse latest(@RequestParam(required = false) String deviceId) {
        String id = resolve(deviceId);
        return readingService.latest(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No readings stored yet for device " + id));
    }

    @GetMapping("/history")
    public List<ReadingResponse> history(@RequestParam(required = false) String deviceId,
                                         @RequestParam(defaultValue = "24") int hours,
                                         @RequestParam(defaultValue = "500") int limit) {
        return readingService.history(resolve(deviceId), hours, limit);
    }

    private String resolve(String deviceId) {
        return deviceId == null || deviceId.isBlank() ? defaultDeviceId : deviceId;
    }
}
