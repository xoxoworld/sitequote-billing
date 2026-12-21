package com.xoxoworld.billing.web;

/** A refusal the API reports as {@code {code, message}} with the code's status. */
public class BillingException extends RuntimeException {

	private final ErrorCode code;

	public BillingException(ErrorCode code) {
		super(code.message());
		this.code = code;
	}

	public ErrorCode code() {
		return code;
	}

}
