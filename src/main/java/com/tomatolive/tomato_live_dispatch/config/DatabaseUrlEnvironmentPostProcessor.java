package com.tomatolive.tomato_live_dispatch.config;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Accepts DATABASE_URL as either a JDBC URL or mysql://user:pass@host:port/db.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

	private static final Pattern MYSQL_URL = Pattern.compile(
			"^mysql://(?:(?<user>[^:@/]+)(?::(?<password>[^@]*))?@)?(?<host>[^:/]+)(?::(?<port>\\d+))?/(?<db>[^?]+)(?<query>\\?.*)?$");

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		String raw = environment.getProperty("DATABASE_URL");
		if (raw == null || raw.isBlank()) {
			return;
		}
		Map<String, Object> mapped = new HashMap<>();
		if (raw.startsWith("jdbc:")) {
			mapped.put("spring.datasource.url", raw);
		}
		else {
			Matcher matcher = MYSQL_URL.matcher(raw);
			if (!matcher.matches()) {
				return;
			}
			String port = matcher.group("port") == null ? "3306" : matcher.group("port");
			String query = matcher.group("query") == null ? "" : matcher.group("query");
			if (query.isEmpty()) {
				query = "?characterEncoding=utf8&serverTimezone=UTC";
			}
			mapped.put("spring.datasource.url",
					"jdbc:mysql://" + matcher.group("host") + ":" + port + "/" + matcher.group("db") + query);
			if (matcher.group("user") != null) {
				mapped.put("spring.datasource.username", decode(matcher.group("user")));
			}
			if (matcher.group("password") != null) {
				mapped.put("spring.datasource.password", decode(matcher.group("password")));
			}
		}
		environment.getPropertySources().addFirst(new MapPropertySource("databaseUrl", mapped));
	}

	private static String decode(String value) {
		return URLDecoder.decode(value, StandardCharsets.UTF_8);
	}

}
