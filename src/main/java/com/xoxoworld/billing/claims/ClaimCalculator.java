package com.xoxoworld.billing.claims;

import com.xoxoworld.billing.claims.ClaimMath.ClaimAmounts;
import com.xoxoworld.billing.claims.ClaimMath.ContractTerms;
import com.xoxoworld.billing.claims.ClaimMath.LineAmounts;
import com.xoxoworld.billing.claims.ClaimMath.PriorState;
import com.xoxoworld.billing.claims.ClaimMath.TradeInput;
import com.xoxoworld.billing.web.BillingException;
import com.xoxoworld.billing.web.ErrorCode;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * The amount of the next progress claim: each trade's amount weighted by its progress, minus what earlier
 * rounds claimed, with the deposit deducted in proportion. The final round (every trade at 100%) takes what
 * rounding left over, so all rounds add up to the contract exactly. A trade's cumulative never goes down: after
 * a cut or a lower percent its line is 0 until progress passes what was already claimed.
 */
public final class ClaimCalculator {

	private static final int VAT_PERCENT = 10;

	private ClaimCalculator() {
	}

	public static ClaimAmounts calculate(ContractTerms c, long depositHeld, List<TradeInput> trades, PriorState prior) {
		List<LineAmounts> lines = new ArrayList<>(trades.size());
		long cumulative = 0;
		boolean finalRound = true;
		for (TradeInput t : trades) {
			long before = prior.cumulativeByStep().getOrDefault(t.stepId(), 0L);
			long cum = Math.max(t.amount() * t.percent() / 100, before);
			lines.add(new LineAmounts(t.stepId(), t.name(), t.amount(), t.percent(), cum, cum - before));
			cumulative += cum;
			finalRound &= t.percent() == 100;
		}
		// Also final when nothing is left to claim below 100%: a trade cut to what it already claimed.
		finalRound |= cumulative >= c.supply();
		long supply = cumulative - prior.supply();
		if (supply <= 0) throw new BillingException(ErrorCode.NOTHING_TO_CLAIM);

		long vat = finalRound ? c.vat() - prior.vat() : supply * VAT_PERCENT / 100;
		long gross = supply + vat;
		long remainingDeposit = Math.max(0, depositHeld - prior.deduction());
		// At least enough that the rest of the deposit fits in the rest of the contract: after a contract
		// change the plain proportion would leave the last round short.
		long leftAfter = c.total() - prior.supply() - prior.vat() - gross;
		long floor = Math.max(0, remainingDeposit - leftAfter);
		// Never more than this round's gross: a deposit paid after early rounds can exceed the last one.
		long deduction = Math.min(gross, finalRound ? remainingDeposit
				: Math.min(remainingDeposit, Math.max(floor, proportion(gross, depositHeld, c.total()))));
		return new ClaimAmounts(supply, vat, gross, deduction, gross - deduction, finalRound, List.copyOf(lines));
	}

	/** {@code a × b / total}, rounded down; the product can pass the range of a long. */
	private static long proportion(long a, long b, long total) {
		if (total == 0) return 0;
		return BigInteger.valueOf(a).multiply(BigInteger.valueOf(b)).divide(BigInteger.valueOf(total)).longValueExact();
	}

}
