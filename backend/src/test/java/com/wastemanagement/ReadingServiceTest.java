package com.wastemanagement;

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
import com.wastemanagement.service.ReadingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReadingServiceTest {

    private WasteReadingRepository readingRepository;
    private DeviceRepository deviceRepository;
    private DeviceEventRepository eventRepository;
    private ReadingService service;

    @BeforeEach
    void setUp() {
        readingRepository = mock(WasteReadingRepository.class);
        deviceRepository = mock(DeviceRepository.class);
        eventRepository = mock(DeviceEventRepository.class);
        service = new ReadingService(readingRepository, deviceRepository, eventRepository, 30);

        when(readingRepository.save(any(WasteReading.class))).thenAnswer(inv -> {
            WasteReading r = inv.getArgument(0);
            r.setId(1L);
            return r;
        });
        when(deviceRepository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void derivesStatusWhenNotProvided() {
        when(deviceRepository.findByDeviceId("ESP32-BIN-01")).thenReturn(Optional.empty());
        when(readingRepository.findTopByDeviceIdOrderByRecordedAtDesc("ESP32-BIN-01"))
                .thenReturn(Optional.empty());

        ReadingResponse response = service.ingest(new ReadingRequest(
                "ESP32-BIN-01", 12.0, 20.0, 67, null, LidStatus.CLOSED, true));

        assertThat(response.garbageStatus()).isEqualTo(GarbageStatus.HALF_FULL);
        assertThat(response.garbagePercentage()).isEqualTo(67);
    }

    @Test
    void registersNewDevice() {
        when(deviceRepository.findByDeviceId("ESP32-BIN-01")).thenReturn(Optional.empty());
        when(readingRepository.findTopByDeviceIdOrderByRecordedAtDesc("ESP32-BIN-01"))
                .thenReturn(Optional.empty());

        service.ingest(new ReadingRequest("ESP32-BIN-01", 12.0, 20.0, 10, null, null, true));

        verify(deviceRepository).save(any(Device.class));
        ArgumentCaptor<DeviceEvent> captor = ArgumentCaptor.forClass(DeviceEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo("DEVICE_REGISTERED");
    }

    @Test
    void doesNotDuplicateThresholdEventsWhenLevelStaysHigh() {
        Device existing = new Device();
        existing.setDeviceId("ESP32-BIN-01");
        when(deviceRepository.findByDeviceId("ESP32-BIN-01")).thenReturn(Optional.of(existing));

        WasteReading previous = new WasteReading();
        previous.setGarbagePercentage(80);
        when(readingRepository.findTopByDeviceIdOrderByRecordedAtDesc("ESP32-BIN-01"))
                .thenReturn(Optional.of(previous));

        service.ingest(new ReadingRequest("ESP32-BIN-01", 12.0, 20.0, 85, null, null, true));

        verify(eventRepository, never()).save(any(DeviceEvent.class));
    }

    @Test
    void recordsEventWhenCrossingNinety() {
        Device existing = new Device();
        existing.setDeviceId("ESP32-BIN-01");
        when(deviceRepository.findByDeviceId("ESP32-BIN-01")).thenReturn(Optional.of(existing));

        WasteReading previous = new WasteReading();
        previous.setGarbagePercentage(88);
        when(readingRepository.findTopByDeviceIdOrderByRecordedAtDesc("ESP32-BIN-01"))
                .thenReturn(Optional.of(previous));

        service.ingest(new ReadingRequest("ESP32-BIN-01", 12.0, 20.0, 92, null, null, true));

        ArgumentCaptor<DeviceEvent> captor = ArgumentCaptor.forClass(DeviceEvent.class);
        verify(eventRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo("WASTE_LEVEL_90");
    }
}
