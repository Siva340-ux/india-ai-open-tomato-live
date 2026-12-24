package com.tomatolive.tomato_live_dispatch.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

	@Bean
	OpenAPI tomatoLiveOpenApi() {
		return new OpenAPI().info(new Info()
				.title("Tomato Live")
				.version("v1")
				.description("Order dispatch and live rider tracking"));
	}

}
