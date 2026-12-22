package com.xoxoworld.billing.claims.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** What sitequote sends to issue the next round: the contract and every priced step's progress right now. */
public record CreateClaimRequest(@NotNull UUID tenantId, @NotNull UUID versionId, @NotNull UUID actorId,
		@NotNull @Valid ContractDto contract, @PositiveOrZero @Max(MAX) long depositHeld,
		@NotEmpty @Size(max = 200) List<@NotNull @Valid TradeDto> trades) {

	/** 2^53 − 1: the largest integer sitequote's JavaScript reads exactly. */
	public static final long MAX = 9_007_199_254_740_991L;

	/** {@code revision} counts accepted contract changes (stage 11); absent means 0, as stage 10 sends. */
	public record ContractDto(@PositiveOrZero @Max(MAX) long supply, @PositiveOrZero @Max(MAX) long vat,
			@PositiveOrZero @Max(MAX) long total, @PositiveOrZero @Max(1_000_000) Integer revision) {

		public int revisionOrZero() {
			return revision == null ? 0 : revision;
		}

	}

	public record TradeDto(@NotNull UUID stepId, @NotBlank @Size(max = 100) String name,
			@Positive @Max(MAX) long amount, @Min(0) @Max(100) int percent) {
	}

}
