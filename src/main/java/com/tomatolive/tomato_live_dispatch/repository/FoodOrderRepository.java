package com.tomatolive.tomato_live_dispatch.repository;

import com.tomatolive.tomato_live_dispatch.domain.OrderStatus;
import com.tomatolive.tomato_live_dispatch.domain.PaymentStatus;
import com.tomatolive.tomato_live_dispatch.entity.FoodOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FoodOrderRepository extends JpaRepository<FoodOrder, String> {

    Optional<FoodOrder> findByIdempotencyKey(String idempotencyKey);

    @Modifying
    @Query("UPDATE FoodOrder o SET o.paymentStatus = :status WHERE o.id = :orderId")
    int updatePaymentStatus(@Param("orderId") String orderId, @Param("status") PaymentStatus status);

    @Modifying
    @Query("UPDATE FoodOrder o SET o.riderId = :riderId WHERE o.id = :orderId AND o.riderId IS NULL AND o.status = :requiredStatus")
    int tryAssignRider(
            @Param("orderId") String orderId,
            @Param("riderId") String riderId,
            @Param("requiredStatus") OrderStatus requiredStatus
    );
}