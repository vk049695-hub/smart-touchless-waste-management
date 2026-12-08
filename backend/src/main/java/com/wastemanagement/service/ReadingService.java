package com.wastemanagement.service;

import com.wastemanagement.dto.DashboardStatsResponse;
import com.wastemanagement.dto.DeviceStatusResponse;
import com.wastemanagement.dto.ReadingRequest;
import com.wastemanagement.dto.ReadingResponse;
import com.wastemanagement.entity.Device;
import com.wastemanagement.entity.DeviceEvent;
import com.wastemanagement.entity.GarbageStatus;
import com.wastemanagement.entity.LidStatus;
import com.wastemanagement.entity.WasteReading;
import com.wastemanagement.repository.DeviceEventRepository;
import com.wastemanagement.repository.DeviceRepository;
import com.wastemanagement.repository.WasteReadingRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class ReadingService {

    private final WasteReadingRepository readingRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceEventRepository eventRepository;
    private final long offlineThresholdSeconds;

    public ReadingService(WasteReadingRepository readingRepository,
                          DeviceRepository deviceRepository,
                          DeviceEventRepository eventRepository,
                          @Value("${app.offline-threshold-seconds:30}") long offlineThresholdSeconds) {
        this.readingRepository = readingRepository;
        this.deviceRepository = deviceRepository;
        this.eventRepository = eventRepository;
        this.offlineThresholdSeconds = offlineThresholdSeconds;
    }

    @Transactional
    public ReadingResponse ingest(ReadingRequest request) {
        Instant now = Instant.now();

        Device device = deviceRepository.findByDeviceId(request.deviceId()).orElse(null);
        boolean newDevice = device == null;
        if (newDevice) {
            device = new Device();
            device.setDeviceId(request.deviceId());
            device.setDeviceName(request.deviceId());
            device.setLocation("Unassigned");
            device.setCreatedAt(now);
        }
        device.setLastSeen(now);
        deviceRepository.save(device);

        Optional<WasteReading> previous = readingRepository.findTopByDeviceIdOrderByRecordedAtDesc(request.deviceId());

        GarbageStatus status = request.garbageStatus() != null
                ? request.garbageStatus()
                : GarbageClassifier.classify(request.garbagePercentage());

        WasteReading reading = new WasteReading();
        reading.setDeviceId(request.deviceId());
        reading.setHandDistance(request.handDistance());
        reading.setGarbageDistance(request.garbageDistance());
        reading.setGarbagePercentage(request.garbagePercentage());
        reading.setGarbageStatus(status);
        reading.setLidStatus(request.lidStatus() != null ? request.lidStatus() : LidStatus.CLOSED);
        reading.setRecordedAt(now);
        WasteReading saved = readingRepository.save(reading);

        if (newDevice) {
            recordEvent(request.deviceId(), "DEVICE_REGISTERED",
                    "Device " + request.deviceId() + " sent its first reading");
        }
        recordThresholdEvents(request.deviceId(), previous.map(WasteReading::getGarbagePercentage).orElse(0),
                request.garbagePercentage(), now);

        return ReadingResponse.from(saved);
    }

    private void recordThresholdEvents(String deviceId, int prevPercentage, int newPercentage, Instant now) {
        if (crossed(prevPercentage, newPercentage, 75)) {
            recordEvent(deviceId, "WASTE_LEVEL_75",
                    "Garbage level crossed 75% (currently " + newPercentage + "%)");
        }
        if (crossed(prevPercentage, newPercentage, 90)) {
            recordEvent(deviceId, "WASTE_LEVEL_90",
                    "Garbage level crossed 90% (currently " + newPercentage + "%)");
        }
        if (crossed(prevPercentage, newPercentage, 100)) {
            recordEvent(deviceId, "BIN_FULL",
                    "Dustbin is FULL (" + newPercentage + "%)");
        }
    }

    private static boolean crossed(int previous, int current, int threshold) {
        return previous < threshold && current >= threshold;
    }

    private void recordEvent(String deviceId, String type, String description) {
        DeviceEvent event = new DeviceEvent();
        event.setDeviceId(deviceId);
        event.setEventType(type);
        event.setDescription(description);
        event.setCreatedAt(Instant.now());
        eventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public Optional<ReadingResponse> latest(String deviceId) {
        return readingRepository.findTopByDeviceIdOrderByRecordedAtDesc(deviceId)
                .map(ReadingResponse::from);
    }

    @Transactional(readOnly = true)
    public List<ReadingResponse> history(String deviceId, int hours, int limit) {
        int safeHours = Math.max(1, Math.min(hours, 720));
        int safeLimit = Math.max(1, Math.min(limit, 2000));
        Instant after = Instant.now().minus(Duration.ofHours(safeHours));
        return readingRepository
                .findByDeviceIdAndRecordedAtAfterOrderByRecordedAtAsc(
                        deviceId, after, PageRequest.of(0, safeLimit))
                .stream()
                .map(ReadingResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DeviceStatusResponse deviceStatus(String deviceId) {
        Instant now = Instant.now();
        return deviceRepository.findByDeviceId(deviceId)
                .map(device -> toStatus(device, now))
                .orElseGet(() -> new DeviceStatusResponse(deviceId, null, null,
                        false, false, null, null, "UP", now));
    }

    private DeviceStatusResponse toStatus(Device device, Instant now) {
        Instant lastSeen = device.getLastSeen();
        Long seconds = lastSeen == null ? null : Duration.between(lastSeen, now).getSeconds();
        boolean online = seconds != null && seconds <= offlineThresholdSeconds;
        return new DeviceStatusResponse(
                device.getDeviceId(),
                device.getDeviceName(),
                device.getLocation(),
                online,
                true,
                lastSeen,
                seconds,
                "UP",
                now
        );
    }

    @Transactional(readOnly = true)
    public DashboardStatsResponse stats(String deviceId) {
        Instant now = Instant.now();
        Instant dayAgo = now.minus(Duration.ofHours(24));

        ReadingResponse latest = latest(deviceId).orElse(null);
        DeviceStatusResponse device = deviceStatus(deviceId);
        long total = readingRepository.countByDeviceId(deviceId);
        long last24 = readingRepository.countByDeviceIdAndRecordedAtAfter(deviceId, dayAgo);
        int max24 = readingRepository.maxPercentageSince(deviceId, dayAgo);
        double avg24 = readingRepository.avgPercentageSince(deviceId, dayAgo);

        return new DashboardStatsResponse(deviceId, latest, device, total, last24,
                max24, Math.round(avg24 * 10.0) / 10.0);
    }
}
