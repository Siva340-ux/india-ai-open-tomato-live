package com.tomatolive.tomato_live_dispatch.repository;

import com.tomatolive.tomato_live_dispatch.entity.ProcessedWebhook;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedWebhookRepository extends JpaRepository<ProcessedWebhook, String> {
}