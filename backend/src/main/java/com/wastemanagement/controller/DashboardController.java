package com.wastemanagement.controller;

import com.wastemanagement.dto.DashboardStatsResponse;
import com.wastemanagement.service.ReadingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final ReadingService readingService;
    private final String defaultDeviceId;

    public DashboardController(ReadingService readingService,
                               @Value("${app.default-device-id:ESP32-BIN-01}") String defaultDeviceId) {
        this.readingService = readingService;
        this.defaultDeviceId = defaultDeviceId;
    }

    @GetMapping("/stats")
    public DashboardStatsResponse stats(@RequestParam(required = false) String deviceId) {
        String id = deviceId == null || deviceId.isBlank() ? defaultDeviceId : deviceId;
        return readingService.stats(id);
    }
}
