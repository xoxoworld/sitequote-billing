package com.xoxoworld.billing.claims;

import com.xoxoworld.billing.claims.ClaimMath.ContractTerms;
import com.xoxoworld.billing.claims.ClaimMath.PriorState;
import com.xoxoworld.billing.claims.ClaimMath.TradeInput;
import com.xoxoworld.billing.claims.dto.ClaimListView;
import com.xoxoworld.billing.claims.dto.ClaimView;
import com.xoxoworld.billing.claims.dto.CreateClaimRequest;
import com.xoxoworld.billing.web.BillingException;
import com.xoxoworld.billing.web.ErrorCode;
import jakarta.persistence.EntityManager;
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

	private final EntityManager em;

	public ClaimService(ContractRepository contracts, ClaimRepository claims, EntityManager em) {
		this.contracts = contracts;
		this.claims = claims;
		this.em = em;
	}

	@Transactional(readOnly = true)
	public ClaimListView list(UUID tenantId, UUID versionId) {
		Optional<ContractEntity> contract = contracts.findById(new ContractEntity.Key(tenantId, versionId));
		if (contract.isEmpty()) return new ClaimListView(null, List.of());
		List<ClaimEntity> rounds = claims.findByTenantIdAndVersionIdOrderByRoundAsc(tenantId, versionId);
		long gross = 0, paid = 0, deducted = 0, held = 0;
		for (ClaimEntity r : rounds) {
			if (!r.isValid()) continue;
			gross += r.gross();
			deducted += r.depositDeduction();
			held = r.depositHeldAtClaim();
			if (r.status() == ClaimStatus.paid) paid += r.amountDue();
		}
		long total = contract.get().total();
		var summary = new ClaimListView.Summary(total, gross, paid, total - gross, held, Math.max(0, held - deducted));
		return new ClaimListView(summary, rounds.stream().map(ClaimView::of).toList());
	}

	/** Records the customer's transfer. Sending it again for a paid round answers the same. */
	@Transactional
	public ClaimView markPaid(UUID tenantId, UUID claimId, UUID actor) {
		ClaimEntity claim = lockedClaim(tenantId, claimId);
		if (claim.status() == ClaimStatus.canceled) throw new BillingException(ErrorCode.INVALID_STATE);
		if (claim.status() == ClaimStatus.issued) claim.markPaid(actor);
		return ClaimView.of(claim);
	}

	/** Only the latest valid round, and only while unpaid: earlier rounds are the basis of later ones. */
	@Transactional
	public ClaimView cancel(UUID tenantId, UUID claimId, UUID actor, String reason) {
		ClaimEntity claim = lockedClaim(tenantId, claimId);
		if (claim.status() == ClaimStatus.canceled) return ClaimView.of(claim);
		int latest = claims.findByTenantIdAndVersionIdOrderByRoundAsc(tenantId, claim.versionId())
			.stream()
			.filter(ClaimEntity::isValid)
			.mapToInt(ClaimEntity::round)
			.max()
			.orElseThrow();
		if (claim.round() != latest) throw new BillingException(ErrorCode.NOT_LATEST);
		if (claim.status() != ClaimStatus.issued) throw new BillingException(ErrorCode.INVALID_STATE);
		claim.cancel(actor, reason.trim());
		return ClaimView.of(claim);
	}

	@Transactional
	public void reset(UUID tenantId, List<UUID> versionIds) {
		contracts.deleteVersions(tenantId, versionIds);
	}

	/** The claim, re-read after taking its version's lock so a racing create, pay or cancel is seen. */
	private ClaimEntity lockedClaim(UUID tenantId, UUID claimId) {
		ClaimEntity claim = claims.findByIdAndTenantId(claimId, tenantId)
			.orElseThrow(() -> new BillingException(ErrorCode.NOT_FOUND));
		contracts.lock(tenantId, claim.versionId());
		em.refresh(claim);
		return claim;
	}

	@Transactional
	public CreateResult create(CreateClaimRequest req, String idempotencyKey) {
		validate(req, idempotencyKey);
		String hash = hash(req);
		var c = req.contract();
		int revision = c.revisionOrZero();
		contracts.insertIfAbsent(req.tenantId(), req.versionId(), c.supply(), c.vat(), c.total(), revision);
		ContractEntity contract = contracts.lock(req.tenantId(), req.versionId()).orElseThrow();

		// Checked under the lock: a concurrent request with the same key has committed by now. A replay comes
		// before the contract checks, so a retry sent before a contract change still gets its round back.
		Optional<ClaimEntity> existing = claims.findByTenantIdAndIdempotencyKey(req.tenantId(), idempotencyKey);
		if (existing.isPresent()) {
			if (!existing.get().requestHash().equals(hash)) throw new BillingException(ErrorCode.IDEMPOTENCY_CONFLICT);
			return new CreateResult(ClaimView.of(existing.get()), true);
		}

		List<ClaimEntity> rounds = claims.findByTenantIdAndVersionIdOrderByRoundAsc(req.tenantId(), req.versionId());
		PriorState prior = prior(rounds);
		if (revision < contract.revision()) throw new BillingException(ErrorCode.STALE_CONTRACT);
		if (revision > contract.revision()) {
			if (belowClaimed(req, prior)) throw new BillingException(ErrorCode.CONTRACT_BELOW_CLAIMED);
			contract.amend(c.supply(), c.vat(), c.total(), revision);
		}
		else if (contract.supply() != c.supply() || contract.vat() != c.vat() || contract.total() != c.total()) {
			throw new BillingException(ErrorCode.CONTRACT_MISMATCH);
		}

		int nextRound = rounds.isEmpty() ? 1 : rounds.getLast().round() + 1;
		var amounts = ClaimCalculator.calculate(new ContractTerms(c.supply(), c.vat(), c.total()), req.depositHeld(),
				req.trades().stream().map(t -> new TradeInput(t.stepId(), t.name().trim(), t.amount(), t.percent())).toList(),
				prior);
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

	/**
	 * A changed contract may not drop below what valid rounds already claimed, in total or for any trade, nor
	 * leave less work than the deposit still to deduct.
	 */
	static boolean belowClaimed(CreateClaimRequest req, PriorState prior) {
		var c = req.contract();
		if (c.supply() < prior.supply()) return true;
		if (c.total() - prior.supply() - prior.vat() < req.depositHeld() - prior.deduction()) return true;
		Map<UUID, Long> amounts = new HashMap<>();
		for (var t : req.trades()) amounts.put(t.stepId(), t.amount());
		for (var e : prior.cumulativeByStep().entrySet()) {
			if (e.getValue() > 0 && amounts.getOrDefault(e.getKey(), 0L) < e.getValue()) return true;
		}
		return false;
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
