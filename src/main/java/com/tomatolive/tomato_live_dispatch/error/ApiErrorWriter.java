package com.tomatolive.tomato_live_dispatch.error;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

public final class ApiErrorWriter {

	private ApiErrorWriter() {
	}

	public static void write(HttpServletResponse response, HttpStatus status, String code, String message,
			Object details) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		String detailsJson = details == null ? "null" : "\"" + escape(String.valueOf(details)) + "\"";
		response.getWriter().write("{\"error\":{\"code\":\"" + escape(code) + "\",\"message\":\""
				+ escape(message) + "\",\"details\":" + detailsJson + "}}");
	}

	private static String escape(String value) {
		return value.replace("\\", "\\\\").replace("\"", "\\\"");
	}

}
