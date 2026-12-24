package com.tomatolive.tomato_live_dispatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

	private String jwtSecret = "";

	private String webhookSecret = "whsec_aiopen_r2_test";

	private boolean evalHooksEnabled;

	public String getJwtSecret() {
		return jwtSecret;
	}

	public void setJwtSecret(String jwtSecret) {
		this.jwtSecret = jwtSecret;
	}

	public String getWebhookSecret() {
		return webhookSecret;
	}

	public void setWebhookSecret(String webhookSecret) {
		this.webhookSecret = webhookSecret;
	}

	public boolean isEvalHooksEnabled() {
		return evalHooksEnabled;
	}

	public void setEvalHooksEnabled(boolean evalHooksEnabled) {
		this.evalHooksEnabled = evalHooksEnabled;
	}

}
