package com.xoxoworld.billing.claims.dto;

import com.xoxoworld.billing.claims.ClaimEntity;
import com.xoxoworld.billing.claims.ClaimLine;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ClaimView(UUID id, int round, String status, long supply, long vat, long gross, long depositDeduction,
		long amountDue, boolean finalRound, Instant createdAt, UUID createdBy, Instant paidAt, Instant canceledAt,
		String cancelReason, List<LineView> lines) {

	public record LineView(UUID stepId, String tradeName, long tradeAmount, int percent, long cumulativeSupply,
			long thisSupply) {

		static LineView of(ClaimLine l) {
			return new LineView(l.stepId(), l.tradeName(), l.tradeAmount(), l.percent(), l.cumulativeSupply(),
					l.thisSupply());
		}

	}

	public static ClaimView of(ClaimEntity c) {
		return new ClaimView(c.id(), c.round(), c.status().name(), c.supply(), c.vat(), c.gross(), c.depositDeduction(),
				c.amountDue(), c.finalRound(), c.createdAt(), c.createdBy(), c.paidAt(), c.canceledAt(),
				c.cancelReason(), c.lines().stream().map(LineView::of).toList());
	}

}
