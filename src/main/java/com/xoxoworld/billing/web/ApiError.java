package com.xoxoworld.billing.web;

public record ApiError(String code, String message) {

	static ApiError of(ErrorCode code) {
		return new ApiError(code.code(), code.message());
	}

}
