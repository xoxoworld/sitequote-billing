package com.xoxoworld.billing.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;

/** One trade's row in a claim. {@code thisSupply} is 0 when the trade's progress went down, never negative. */
@Embeddable
public class ClaimLine {

	@Column(name = "position")
	private int position;

	@Column(name = "step_id")
	private UUID stepId;

	@Column(name = "trade_name")
	private String tradeName;

	@Column(name = "trade_amount")
	private long tradeAmount;

	@Column(name = "percent")
	private int percent;

	@Column(name = "cumulative_supply")
	private long cumulativeSupply;

	@Column(name = "this_supply")
	private long thisSupply;

	protected ClaimLine() {
	}

	ClaimLine(int position, ClaimMath.LineAmounts l) {
		this.position = position;
		this.stepId = l.stepId();
		this.tradeName = l.name();
		this.tradeAmount = l.tradeAmount();
		this.percent = l.percent();
		this.cumulativeSupply = l.cumulativeSupply();
		this.thisSupply = l.thisSupply();
	}

	public int position() {
		return position;
	}

	public UUID stepId() {
		return stepId;
	}

	public String tradeName() {
		return tradeName;
	}

	public long tradeAmount() {
		return tradeAmount;
	}

	public int percent() {
		return percent;
	}

	public long cumulativeSupply() {
		return cumulativeSupply;
	}

	public long thisSupply() {
		return thisSupply;
	}

}
