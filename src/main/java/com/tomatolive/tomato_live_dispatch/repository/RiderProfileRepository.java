package com.tomatolive.tomato_live_dispatch.repository;

import com.tomatolive.tomato_live_dispatch.entity.RiderProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RiderProfileRepository extends JpaRepository<RiderProfile, String> {

    @Modifying
    @Query("""
            UPDATE RiderProfile r
            SET r.activeOrders = r.activeOrders + 1
            WHERE r.userId = :riderId
              AND r.activeOrders < r.capacity
            """)
    int tryIncrementActiveOrders(@Param("riderId") String riderId);

    @Modifying
    @Query("""
            UPDATE RiderProfile r
            SET r.activeOrders = CASE WHEN r.activeOrders > 0 THEN r.activeOrders - 1 ELSE 0 END
            WHERE r.userId = :riderId
            """)
    int decrementActiveOrders(@Param("riderId") String riderId);
}