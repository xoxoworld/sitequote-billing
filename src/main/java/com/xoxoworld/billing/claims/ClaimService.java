package com.xoxoworld.billing.claims;

import com.xoxoworld.billing.claims.ClaimMath.ContractTerms;
import com.xoxoworld.billing.claims.ClaimMath.PriorState;
import com.xoxoworld.billing.claims.ClaimMath.TradeInput;
import com.xoxoworld.billing.claims.dto.ClaimView;
import com.xoxoworld.billing.claims.dto.CreateClaimRequest;
import com.xoxoworld.billing.web.BillingException;
import com.xoxoworld.billing.web.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ClaimService {

	public record CreateResult(ClaimView claim, boolean replayed) {
	}

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ContractRepository contracts;

	private final ClaimRepository claims;

	public ClaimService(ContractRepository contracts, ClaimRepository claims) {
		this.contracts = contracts;
		this.claims = claims;
	}

	@Transactional
	public CreateResult create(CreateClaimRequest req, String idempotencyKey) {
		validate(req, idempotencyKey);
		String hash = hash(req);
		var c = req.contract();
		contracts.insertIfAbsent(req.tenantId(), req.versionId(), c.supply(), c.vat(), c.total());
		ContractEntity contract = contracts.lock(req.tenantId(), req.versionId()).orElseThrow();
		if (contract.supply() != c.supply() || contract.vat() != c.vat() || contract.total() != c.total()) {
			throw new BillingException(ErrorCode.CONTRACT_MISMATCH);
		}

		// Checked under the lock: a concurrent request with the same key has committed by now.
		Optional<ClaimEntity> existing = claims.findByTenantIdAndIdempotencyKey(req.tenantId(), idempotencyKey);
		if (existing.isPresent()) {
			if (!existing.get().requestHash().equals(hash)) throw new BillingException(ErrorCode.IDEMPOTENCY_CONFLICT);
			return new CreateResult(ClaimView.of(existing.get()), true);
		}

		List<ClaimEntity> rounds = claims.findByTenantIdAndVersionIdOrderByRoundAsc(req.tenantId(), req.versionId());
		int nextRound = rounds.isEmpty() ? 1 : rounds.getLast().round() + 1;
		var amounts = ClaimCalculator.calculate(new ContractTerms(c.supply(), c.vat(), c.total()), req.depositHeld(),
				req.trades().stream().map(t -> new TradeInput(t.stepId(), t.name().trim(), t.amount(), t.percent())).toList(),
				prior(rounds));
		ClaimEntity saved = claims.save(ClaimEntity.issue(req.tenantId(), req.versionId(), nextRound, amounts,
				req.depositHeld(), idempotencyKey, hash, req.actorId()));
		return new CreateResult(ClaimView.of(saved), false);
	}

	/** What the valid rounds add up to; per-step cumulative comes from the latest valid round. */
	static PriorState prior(List<ClaimEntity> rounds) {
		long supply = 0, vat = 0, deduction = 0;
		Map<UUID, Long> cumulative = new HashMap<>();
		for (ClaimEntity r : rounds) {
			if (!r.isValid()) continue;
			supply += r.supply();
			vat += r.vat();
			deduction += r.depositDeduction();
			cumulative.clear();
			for (ClaimLine l : r.lines()) cumulative.put(l.stepId(), l.cumulativeSupply());
		}
		return new PriorState(cumulative, supply, vat, deduction);
	}

	private static void validate(CreateClaimRequest req, String key) {
		var c = req.contract();
		boolean ok = key.length() >= 1 && key.length() <= 100 && c.supply() + c.vat() == c.total()
				&& req.depositHeld() <= c.total();
		var steps = new HashSet<UUID>();
		for (var t : req.trades()) ok &= steps.add(t.stepId());
		if (!ok) throw new BillingException(ErrorCode.INVALID_REQUEST);
		long sum = 0;
		for (var t : req.trades()) sum = Math.addExact(sum, t.amount());
		if (sum != c.supply()) throw new BillingException(ErrorCode.TRADES_MISMATCH);
	}

	private static String hash(CreateClaimRequest req) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsString(req).getBytes(StandardCharsets.UTF_8));
			return java.util.HexFormat.of().formatHex(d);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
