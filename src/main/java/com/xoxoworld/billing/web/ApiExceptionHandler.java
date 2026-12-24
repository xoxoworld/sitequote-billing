package com.xoxoworld.billing.web;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Every error leaves as {code, message}; unexpected ones keep their stack trace in the log only. */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(BillingException.class)
	ResponseEntity<ApiError> billing(BillingException e) {
		return ResponseEntity.status(e.code().status()).body(ApiError.of(e.code()));
	}

	@ExceptionHandler({ MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
			HttpMessageNotReadableException.class, MissingRequestHeaderException.class,
			MethodArgumentTypeMismatchException.class, ConstraintViolationException.class })
	ResponseEntity<ApiError> invalid(Exception e) {
		return ResponseEntity.badRequest().body(ApiError.of(ErrorCode.INVALID_REQUEST));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> unexpected(Exception e) {
		// Spring's own 4xx (no such route, wrong method or content type) is the caller's mistake, not ours.
		if (e instanceof ErrorResponse r && r.getStatusCode().is4xxClientError()) {
			ErrorCode code = r.getStatusCode().value() == 404 ? ErrorCode.NOT_FOUND : ErrorCode.INVALID_REQUEST;
			return ResponseEntity.status(r.getStatusCode()).headers(r.getHeaders()).body(ApiError.of(code));
		}
		log.error("unexpected error", e);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ApiError("internal", "처리하지 못했습니다."));
	}

}
