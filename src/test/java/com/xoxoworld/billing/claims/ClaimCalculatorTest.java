package com.xoxoworld.billing.claims;

import static com.xoxoworld.billing.claims.ClaimCalculator.calculate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xoxoworld.billing.claims.ClaimMath.ClaimAmounts;
import com.xoxoworld.billing.claims.ClaimMath.ContractTerms;
import com.xoxoworld.billing.claims.ClaimMath.LineAmounts;
import com.xoxoworld.billing.claims.ClaimMath.PriorState;
import com.xoxoworld.billing.claims.ClaimMath.TradeInput;
import com.xoxoworld.billing.web.BillingException;
import com.xoxoworld.billing.web.ErrorCode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClaimCalculatorTest {

	private static final UUID S1 = UUID.randomUUID();
	private static final UUID S2 = UUID.randomUUID();
	private static final ContractTerms DEMO = new ContractTerms(10_500_000, 1_050_000, 11_550_000);

	private static TradeInput t(UUID id, String name, long amount, int percent) {
		return new TradeInput(id, name, amount, percent);
	}

	/** The prior state after claim r on top of p. */
	private static PriorState after(PriorState p, ClaimAmounts r) {
		Map<UUID, Long> cum = new HashMap<>();
		for (LineAmounts l : r.lines()) cum.put(l.stepId(), l.cumulativeSupply());
		return new PriorState(cum, p.supply() + r.supply(), p.vat() + r.vat(), p.deduction() + r.depositDeduction());
	}

	private static ClaimAmounts first() {
		return calculate(DEMO, 1_155_000, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 10_000_000, 30)), PriorState.NONE);
	}

	@Test
	void weightsByTradeAmount() {
		ClaimAmounts r = first();
		assertThat(r.supply()).isEqualTo(3_500_000);
		assertThat(r.vat()).isEqualTo(350_000);
		assertThat(r.gross()).isEqualTo(3_850_000);
		assertThat(r.depositDeduction()).isEqualTo(385_000);
		assertThat(r.amountDue()).isEqualTo(3_465_000);
		assertThat(r.finalRound()).isFalse();
		assertThat(r.lines()).extracting(LineAmounts::thisSupply).containsExactly(500_000L, 3_000_000L);
	}

	@Test
	void secondRoundSubtractsPrior() {
		ClaimAmounts r = calculate(DEMO, 1_155_000, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 10_000_000, 60)),
				after(PriorState.NONE, first()));
		assertThat(r.supply()).isEqualTo(3_000_000);
		assertThat(r.vat()).isEqualTo(300_000);
		assertThat(r.depositDeduction()).isEqualTo(330_000);
		assertThat(r.amountDue()).isEqualTo(2_970_000);
		assertThat(r.lines()).extracting(LineAmounts::thisSupply).containsExactly(0L, 3_000_000L);
		assertThat(r.lines()).extracting(LineAmounts::cumulativeSupply).containsExactly(500_000L, 6_000_000L);
	}

	@Test
	void finalRoundClosesExactly() {
		ContractTerms c = new ContractTerms(1_000_000, 100_000, 1_100_000);
		long deposit = 110_000;
		PriorState p = PriorState.NONE;
		ClaimAmounts last = null;
		for (int pct : new int[] { 33, 67, 100 }) {
			last = calculate(c, deposit, List.of(t(S1, "a", 333_333, pct), t(S2, "b", 666_667, pct)), p);
			p = after(p, last);
		}
		assertThat(last.finalRound()).isTrue();
		assertThat(p.supply()).isEqualTo(c.supply());
		assertThat(p.vat()).isEqualTo(c.vat());
		assertThat(p.deduction()).isEqualTo(deposit);
	}

	@Test
	void anySplitSumsExactly() {
		Random rnd = new Random(42);
		for (int run = 0; run < 200; run++) {
			int n = 1 + rnd.nextInt(6);
			List<UUID> ids = new ArrayList<>();
			long[] amounts = new long[n];
			long supply = 0;
			for (int i = 0; i < n; i++) {
				ids.add(UUID.randomUUID());
				amounts[i] = 1 + (rnd.nextLong() >>> 24); // up to 2^40
				supply += amounts[i];
			}
			long vat = supply * 10 / 100;
			ContractTerms c = new ContractTerms(supply, vat, supply + vat);
			long deposit = c.total() * 10 / 100;
			int[] pct = new int[n];
			PriorState p = PriorState.NONE;
			boolean done = false;
			while (!done) {
				boolean all = true;
				for (int i = 0; i < n; i++) {
					pct[i] = Math.min(100, pct[i] + rnd.nextInt(40));
					all &= pct[i] == 100;
				}
				List<TradeInput> trades = new ArrayList<>();
				for (int i = 0; i < n; i++) trades.add(t(ids.get(i), "t" + i, amounts[i], pct[i]));
				try {
					ClaimAmounts r = calculate(c, deposit, trades, p);
					assertThat(r.amountDue()).isNotNegative();
					assertThat(r.gross()).isEqualTo(r.supply() + r.vat());
					p = after(p, r);
				}
				catch (BillingException e) {
					assertThat(e.code()).isEqualTo(ErrorCode.NOTHING_TO_CLAIM);
					assertThat(all).isFalse();
				}
				done = all;
			}
			assertThat(p.supply()).isEqualTo(c.supply());
			assertThat(p.vat()).isEqualTo(c.vat());
			assertThat(p.deduction()).isEqualTo(deposit);
		}
	}

	@Test
	void claimingTheWholeContractIsFinalBelow100() {
		// 골조 claimed 6,000,000 at 60%, then cut to exactly that: finishing 철거 claims everything left.
		PriorState p = new PriorState(Map.of(S1, 250_000L, S2, 6_000_000L), 6_250_000, 625_000, 0);
		ContractTerms amended = new ContractTerms(6_500_000, 650_003, 7_150_003);
		ClaimAmounts r = calculate(amended, 0, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 6_000_000, 60)), p);
		assertThat(r.finalRound()).isTrue();
		assertThat(r.vat()).isEqualTo(25_003);
	}

	@Test
	void anySplitWithDropsAndChangesSumsExactly() {
		Random rnd = new Random(7);
		int checked = 0;
		for (int run = 0; run < 300; run++) {
			boolean settled = false;
			int n = 1 + rnd.nextInt(5);
			List<UUID> ids = new ArrayList<>();
			long[] amounts = new long[n];
			for (int i = 0; i < n; i++) {
				ids.add(UUID.randomUUID());
				amounts[i] = 1_000 + (rnd.nextLong() >>> 30);
			}
			ContractTerms c = terms(amounts);
			long deposit = c.total() * (rnd.nextInt(60)) / 100;
			int[] pct = new int[n];
			PriorState p = PriorState.NONE;
			for (int round = 0; round < 40; round++) {
				boolean last = round == 39;
				if (!last && rnd.nextInt(4) == 0) {
					// A contract change billing would accept: no trade below its claim, the rest of the
					// deposit still fits in the rest of the contract.
					long[] next = amounts.clone();
					for (int i = 0; i < n; i++) {
						long claimed = p.cumulativeByStep().getOrDefault(ids.get(i), 0L);
						next[i] = Math.max(claimed, amounts[i] + (rnd.nextLong() % (amounts[i] / 2 + 1)));
					}
					ContractTerms nc = terms(next);
					if (nc.total() - p.supply() - p.vat() >= deposit - p.deduction() && !nc.equals(c)) {
						amounts = next;
						c = nc;
						settled = false;
					}
				}
				for (int i = 0; i < n; i++) {
					pct[i] = last ? 100 : Math.clamp(pct[i] + rnd.nextInt(50) - 15, 0, 100);
				}
				List<TradeInput> trades = new ArrayList<>();
				for (int i = 0; i < n; i++) trades.add(t(ids.get(i), "t" + i, amounts[i], pct[i]));
				try {
					ClaimAmounts r = calculate(c, deposit, trades, p);
					assertThat(r.lines()).allSatisfy(l -> assertThat(l.thisSupply()).isNotNegative());
					assertThat(r.amountDue()).isNotNegative();
					p = after(p, r);
					settled = r.finalRound();
				}
				catch (BillingException e) {
					assertThat(e.code()).isEqualTo(ErrorCode.NOTHING_TO_CLAIM);
				}
			}
			// A change that cut every trade to what it had claimed leaves no round to settle in.
			if (!settled) continue;
			checked++;
			assertThat(p.supply()).isEqualTo(c.supply());
			assertThat(p.vat()).isEqualTo(c.vat());
			assertThat(p.deduction()).as("run %d", run).isEqualTo(deposit);
		}
		assertThat(checked).isGreaterThan(250);
	}

	private static ContractTerms terms(long[] amounts) {
		long supply = 0;
		for (long a : amounts) supply += a;
		long vat = supply / 10;
		return new ContractTerms(supply, vat, supply + vat);
	}

	@Test
	void nothingLeftThrows() {
		assertThatThrownBy(() -> calculate(DEMO, 1_155_000,
				List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 10_000_000, 30)), after(PriorState.NONE, first())))
			.isInstanceOfSatisfying(BillingException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOTHING_TO_CLAIM));
	}

	@Test
	void lineNeverNegativeWhenPercentDrops() {
		ClaimAmounts r = calculate(DEMO, 1_155_000, List.of(t(S1, "철거", 500_000, 80), t(S2, "골조", 10_000_000, 60)),
				after(PriorState.NONE, first()));
		assertThat(r.lines().get(0).thisSupply()).isZero();
		assertThat(r.lines().get(0).cumulativeSupply()).isEqualTo(500_000);
		assertThat(r.supply()).isEqualTo(3_000_000);
	}

	@Test
	void reducedTradeLineIsZero() {
		// 골조 10,000,000 at 60% claimed 6,000,000; amended to 8,000,000 (supply 8,500,000).
		PriorState p = new PriorState(Map.of(S1, 500_000L, S2, 6_000_000L), 6_500_000, 650_000, 0);
		ContractTerms amended = new ContractTerms(8_500_000, 850_000, 9_350_000);
		assertThatThrownBy(() -> calculate(amended, 0, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 8_000_000, 60)), p))
			.isInstanceOfSatisfying(BillingException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOTHING_TO_CLAIM));
		ClaimAmounts r = calculate(amended, 0, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 8_000_000, 90)), p);
		assertThat(r.lines().get(1).cumulativeSupply()).isEqualTo(7_200_000);
		assertThat(r.supply()).isEqualTo(1_200_000);
	}

	@Test
	void depositShrunkBelowDeductedGivesZero() {
		ClaimAmounts r = calculate(DEMO, 200_000, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 10_000_000, 60)),
				after(PriorState.NONE, first()));
		assertThat(r.depositDeduction()).isZero();
		assertThat(r.amountDue()).isEqualTo(r.gross());
	}

	@Test
	void depositPaidLateNeverMakesFinalRoundNegative() {
		ContractTerms c = new ContractTerms(1_000, 100, 1_100);
		ClaimAmounts r1 = calculate(c, 0, List.of(t(S1, "a", 1_000, 99)), PriorState.NONE);
		ClaimAmounts last = calculate(c, 500, List.of(t(S1, "a", 1_000, 100)), after(PriorState.NONE, r1));
		assertThat(last.depositDeduction()).isEqualTo(last.gross());
		assertThat(last.amountDue()).isZero();
	}

	@Test
	void noDepositMeansNoDeduction() {
		ClaimAmounts r = calculate(DEMO, 0, List.of(t(S1, "철거", 500_000, 100), t(S2, "골조", 10_000_000, 30)), PriorState.NONE);
		assertThat(r.depositDeduction()).isZero();
	}

	@Test
	void largeAmountsDoNotOverflow() {
		long supply = 8_000_000_000_000_000L;
		ContractTerms c = new ContractTerms(supply, supply / 10, supply + supply / 10);
		long deposit = c.total() / 10;
		ClaimAmounts r = calculate(c, deposit, List.of(t(S1, "a", supply, 50)), PriorState.NONE);
		assertThat(r.depositDeduction()).isEqualTo(r.gross() / 10);
	}

}
