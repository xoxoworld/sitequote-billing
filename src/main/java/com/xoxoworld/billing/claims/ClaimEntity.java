package com.xoxoworld.billing.claims;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "claims")
public class ClaimEntity {

	@Id
	private UUID id;

	@Column(name = "tenant_id")
	private UUID tenantId;

	@Column(name = "version_id")
	private UUID versionId;

	private int round;

	@Enumerated(EnumType.STRING)
	private ClaimStatus status;

	private long supply;

	private long vat;

	private long gross;

	@Column(name = "deposit_deduction")
	private long depositDeduction;

	@Column(name = "amount_due")
	private long amountDue;

	@Column(name = "deposit_held_at_claim")
	private long depositHeldAtClaim;

	@Column(name = "final_round")
	private boolean finalRound;

	@Column(name = "idempotency_key")
	private String idempotencyKey;

	@Column(name = "request_hash")
	private String requestHash;

	@Column(name = "created_by")
	private UUID createdBy;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "paid_at")
	private Instant paidAt;

	@Column(name = "paid_by")
	private UUID paidBy;

	@Column(name = "canceled_at")
	private Instant canceledAt;

	@Column(name = "canceled_by")
	private UUID canceledBy;

	@Column(name = "cancel_reason")
	private String cancelReason;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "claim_lines", joinColumns = @JoinColumn(name = "claim_id"))
	@OrderBy("position")
	private List<ClaimLine> lines = new ArrayList<>();

	protected ClaimEntity() {
	}

	static ClaimEntity issue(UUID tenantId, UUID versionId, int round, ClaimMath.ClaimAmounts a, long depositHeld,
			String idempotencyKey, String requestHash, UUID actor) {
		ClaimEntity c = new ClaimEntity();
		c.id = UUID.randomUUID();
		c.tenantId = tenantId;
		c.versionId = versionId;
		c.round = round;
		c.status = ClaimStatus.issued;
		c.supply = a.supply();
		c.vat = a.vat();
		c.gross = a.gross();
		c.depositDeduction = a.depositDeduction();
		c.amountDue = a.amountDue();
		c.depositHeldAtClaim = depositHeld;
		c.finalRound = a.finalRound();
		c.idempotencyKey = idempotencyKey;
		c.requestHash = requestHash;
		c.createdBy = actor;
		c.createdAt = Instant.now();
		for (int i = 0; i < a.lines().size(); i++) c.lines.add(new ClaimLine(i, a.lines().get(i)));
		return c;
	}

	public UUID id() {
		return id;
	}

	public UUID tenantId() {
		return tenantId;
	}

	public UUID versionId() {
		return versionId;
	}

	public int round() {
		return round;
	}

	public ClaimStatus status() {
		return status;
	}

	public long supply() {
		return supply;
	}

	public long vat() {
		return vat;
	}

	public long gross() {
		return gross;
	}

	public long depositDeduction() {
		return depositDeduction;
	}

	public long amountDue() {
		return amountDue;
	}

	public long depositHeldAtClaim() {
		return depositHeldAtClaim;
	}

	public boolean finalRound() {
		return finalRound;
	}

	public String requestHash() {
		return requestHash;
	}

	public UUID createdBy() {
		return createdBy;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant paidAt() {
		return paidAt;
	}

	public UUID paidBy() {
		return paidBy;
	}

	public Instant canceledAt() {
		return canceledAt;
	}

	public UUID canceledBy() {
		return canceledBy;
	}

	public String cancelReason() {
		return cancelReason;
	}

	public List<ClaimLine> lines() {
		return lines;
	}

	public boolean isValid() {
		return status != ClaimStatus.canceled;
	}

	void markPaid(UUID actor) {
		status = ClaimStatus.paid;
		paidAt = Instant.now();
		paidBy = actor;
	}

	void cancel(UUID actor, String reason) {
		status = ClaimStatus.canceled;
		canceledAt = Instant.now();
		canceledBy = actor;
		cancelReason = reason;
	}

}
