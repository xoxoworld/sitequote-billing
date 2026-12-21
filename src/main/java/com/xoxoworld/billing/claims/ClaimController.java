package com.xoxoworld.billing.claims;

import com.xoxoworld.billing.claims.dto.ActorRequest;
import com.xoxoworld.billing.claims.dto.CancelRequest;
import com.xoxoworld.billing.claims.dto.ClaimListView;
import com.xoxoworld.billing.claims.dto.ClaimView;
import com.xoxoworld.billing.claims.dto.CreateClaimRequest;
import com.xoxoworld.billing.claims.dto.ResetRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1")
public class ClaimController {

	private final ClaimService service;

	public ClaimController(ClaimService service) {
		this.service = service;
	}

	@GetMapping("/tenants/{tenantId}/versions/{versionId}/claims")
	ClaimListView list(@PathVariable UUID tenantId, @PathVariable UUID versionId) {
		return service.list(tenantId, versionId);
	}

	@PostMapping("/tenants/{tenantId}/claims/{id}/paid")
	ClaimView paid(@PathVariable UUID tenantId, @PathVariable UUID id, @Valid @RequestBody ActorRequest req) {
		return service.markPaid(tenantId, id, req.actorId());
	}

	@PostMapping("/tenants/{tenantId}/claims/{id}/cancel")
	ClaimView cancel(@PathVariable UUID tenantId, @PathVariable UUID id, @Valid @RequestBody CancelRequest req) {
		return service.cancel(tenantId, id, req.actorId(), req.reason());
	}

	@PostMapping("/tenants/{tenantId}/reset")
	ResponseEntity<Void> reset(@PathVariable UUID tenantId, @Valid @RequestBody ResetRequest req) {
		service.reset(tenantId, req.versionIds());
		return ResponseEntity.noContent().build();
	}

	/** 201 for a new round, 200 when the same Idempotency-Key and body come again. */
	@PostMapping("/claims")
	ResponseEntity<ClaimView> create(@Valid @RequestBody CreateClaimRequest req,
			@RequestHeader("Idempotency-Key") String key) {
		ClaimService.CreateResult r = service.create(req, key);
		return ResponseEntity.status(r.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(r.claim());
	}

}
