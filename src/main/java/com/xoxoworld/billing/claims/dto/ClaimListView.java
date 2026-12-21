package com.xoxoworld.billing.claims.dto;

import java.util.List;

/** Every round of a version, canceled ones included; {@code summary} is null before the first claim. */
public record ClaimListView(Summary summary, List<ClaimView> claims) {

	public record Summary(long contractTotal, long claimedGross, long paidAmount, long remainingContract,
			long depositHeld, long remainingDeposit) {
	}

}
