package com.tomatolive.tomato_live_dispatch.config;

import com.tomatolive.tomato_live_dispatch.error.ApiErrorWriter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(
								"/docs",
								"/docs/**",
								"/swagger-ui.html",
								"/swagger-ui/**",
								"/v3/api-docs",
								"/v3/api-docs/**",
								"/webjars/**",
								"/api/eval/**",
								"/error",
								"/actuator/health",
								"/actuator/health/**")
						.permitAll()
						.anyRequest()
						.permitAll())
				.exceptionHandling(handler -> handler.authenticationEntryPoint((request, response, authException) ->
						ApiErrorWriter.write(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
								"Missing or invalid token", null)))
				.build();
	}

}
