package com.xoxoworld.billing.claims;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The values the claim calculation reads and returns. All amounts are integer won. */
public final class ClaimMath {

	private ClaimMath() {
	}

	public record ContractTerms(long supply, long vat, long total) {
	}

	public record TradeInput(UUID stepId, String name, long amount, int percent) {
	}

	/**
	 * What the valid (not canceled) earlier rounds add up to. {@code cumulativeByStep} is the latest valid
	 * round's cumulative supply per step.
	 */
	public record PriorState(Map<UUID, Long> cumulativeByStep, long supply, long vat, long deduction) {

		public static final PriorState NONE = new PriorState(Map.of(), 0, 0, 0);

	}

	public record LineAmounts(UUID stepId, String name, long tradeAmount, int percent, long cumulativeSupply,
			long thisSupply) {
	}

	public record ClaimAmounts(long supply, long vat, long gross, long depositDeduction, long amountDue,
			boolean finalRound, List<LineAmounts> lines) {
	}

}
