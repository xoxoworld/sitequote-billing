package com.xoxoworld.billing.web;

import org.springframework.http.HttpStatus;

/** Every error the internal API can answer with; the code is what sitequote branches on. */
public enum ErrorCode {

	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다."),
	NOTHING_TO_CLAIM(HttpStatus.BAD_REQUEST, "청구할 금액이 없습니다."),
	TRADES_MISMATCH(HttpStatus.BAD_REQUEST, "공종 금액 합계가 계약 공급가액과 다릅니다."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "서명이 올바르지 않습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "청구를 찾을 수 없습니다."),
	CONTRACT_MISMATCH(HttpStatus.CONFLICT, "계약 금액이 이전 청구와 다릅니다."),
	STALE_CONTRACT(HttpStatus.CONFLICT, "계약 금액이 더 최근에 바뀌었습니다."),
	CONTRACT_BELOW_CLAIMED(HttpStatus.CONFLICT, "바뀐 계약 금액이 이미 청구한 금액보다 작습니다."),
	INVALID_STATE(HttpStatus.CONFLICT, "지금 상태에서는 할 수 없습니다."),
	NOT_LATEST(HttpStatus.CONFLICT, "가장 최근 회차만 취소할 수 있습니다."),
	IDEMPOTENCY_CONFLICT(HttpStatus.UNPROCESSABLE_CONTENT, "같은 요청 키로 다른 내용이 왔습니다.");

	private final HttpStatus status;

	private final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	public String code() {
		return name().toLowerCase();
	}

	public HttpStatus status() {
		return status;
	}

	public String message() {
		return message;
	}

}
