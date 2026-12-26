package com.tomatolive.tomato_live_dispatch.repository;

import com.tomatolive.tomato_live_dispatch.entity.RestaurantProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantProfileRepository extends JpaRepository<RestaurantProfile, String> {
}