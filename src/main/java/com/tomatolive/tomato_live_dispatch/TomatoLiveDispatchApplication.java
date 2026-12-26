package com.tomatolive.tomato_live_dispatch;

import com.tomatolive.tomato_live_dispatch.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(AppProperties.class)
public class TomatoLiveDispatchApplication {
    public static void main(String[] args) {
        SpringApplication.run(TomatoLiveDispatchApplication.class, args);
    }
}