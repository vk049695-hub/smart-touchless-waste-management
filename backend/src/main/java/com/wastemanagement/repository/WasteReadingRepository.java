package com.wastemanagement.repository;

import com.wastemanagement.entity.WasteReading;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WasteReadingRepository extends JpaRepository<WasteReading, Long> {

    Optional<WasteReading> findTopByDeviceIdOrderByRecordedAtDesc(String deviceId);

    List<WasteReading> findByDeviceIdAndRecordedAtAfterOrderByRecordedAtAsc(
            String deviceId, Instant after, Pageable pageable);

    long countByDeviceId(String deviceId);

    long countByDeviceIdAndRecordedAtAfter(String deviceId, Instant after);

    @Query("select coalesce(max(r.garbagePercentage), 0) from WasteReading r " +
            "where r.deviceId = :deviceId and r.recordedAt >= :after")
    int maxPercentageSince(@Param("deviceId") String deviceId, @Param("after") Instant after);

    @Query("select coalesce(avg(r.garbagePercentage), 0) from WasteReading r " +
            "where r.deviceId = :deviceId and r.recordedAt >= :after")
    double avgPercentageSince(@Param("deviceId") String deviceId, @Param("after") Instant after);
}
