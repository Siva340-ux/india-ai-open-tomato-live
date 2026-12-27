package com.tomatolive.tomato_live_dispatch.error;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorResponse> handleApi(ApiException exception) {
		return ResponseEntity.status(exception.getStatus())
				.body(ErrorResponse.of(exception.getCode(), exception.getMessage(), exception.getDetails()));
	}

	@ExceptionHandler(ResponseStatusException.class)
	public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException exception) {
		HttpStatusCode statusCode = exception.getStatusCode();
		String code = mapCode(statusCode.value());
		String message = exception.getReason() != null ? exception.getReason() : statusCode.toString();
		return ResponseEntity.status(statusCode)
				.body(ErrorResponse.of(code, message, null));
	}

	@ExceptionHandler(ErrorResponseException.class)
	public ResponseEntity<ErrorResponse> handleErrorResponse(ErrorResponseException exception) {
		HttpStatusCode statusCode = exception.getStatusCode();
		String code = mapCode(statusCode.value());
		String message = exception.getBody().getDetail() != null
				? exception.getBody().getDetail()
				: exception.getMessage();
		return ResponseEntity.status(statusCode)
				.body(ErrorResponse.of(code, message, null));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
		return ResponseEntity.badRequest()
				.body(ErrorResponse.of("VALIDATION", "Validation failed", null));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException exception) {
		return ResponseEntity.badRequest().body(ErrorResponse.of("VALIDATION", "Invalid JSON", null));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(ErrorResponse.of("CONFLICT", "Conflict with existing resource state", null));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ErrorResponse> handleMissing(NoResourceFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(ErrorResponse.of("NOT_FOUND", "No such route", null));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(ErrorResponse.of("INTERNAL", "Something went wrong", null));
	}

	private String mapCode(int status) {
		return switch (status) {
			case 400 -> "VALIDATION";
			case 401 -> "UNAUTHORIZED";
			case 403 -> "FORBIDDEN";
			case 404 -> "NOT_FOUND";
			case 409 -> "CONFLICT";
			default -> "INTERNAL";
		};
	}

}