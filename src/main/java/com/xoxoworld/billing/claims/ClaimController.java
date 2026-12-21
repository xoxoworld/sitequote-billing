package com.xoxoworld.billing.claims;

import com.xoxoworld.billing.claims.dto.ClaimView;
import com.xoxoworld.billing.claims.dto.CreateClaimRequest;
import jakarta.validation.Valid;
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

	/** 201 for a new round, 200 when the same Idempotency-Key and body come again. */
	@PostMapping("/claims")
	ResponseEntity<ClaimView> create(@Valid @RequestBody CreateClaimRequest req,
			@RequestHeader("Idempotency-Key") String key) {
		ClaimService.CreateResult r = service.create(req, key);
		return ResponseEntity.status(r.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(r.claim());
	}

}
