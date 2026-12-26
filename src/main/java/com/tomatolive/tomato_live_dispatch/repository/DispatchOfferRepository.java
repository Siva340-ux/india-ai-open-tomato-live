package com.tomatolive.tomato_live_dispatch.repository;

import com.tomatolive.tomato_live_dispatch.entity.DispatchOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface DispatchOfferRepository extends JpaRepository<DispatchOffer, String> {

    List<DispatchOffer> findByRiderIdAndStatus(String riderId, String status);

    boolean existsByOrderIdAndRiderId(String orderId, String riderId);

    Optional<DispatchOffer> findByIdAndRiderId(String id, String riderId);

    List<DispatchOffer> findByStatusAndExpiresAtBefore(String status, Instant cutoff);

    @Modifying
    @Query("UPDATE DispatchOffer d SET d.status = 'EXPIRED' WHERE d.orderId = :orderId AND d.status = 'PENDING' AND d.id <> :acceptedOfferId")
    int expireOtherPendingOffers(@Param("orderId") String orderId, @Param("acceptedOfferId") String acceptedOfferId);
}