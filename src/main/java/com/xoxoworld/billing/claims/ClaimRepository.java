package com.xoxoworld.billing.claims;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimRepository extends JpaRepository<ClaimEntity, UUID> {

	Optional<ClaimEntity> findByIdAndTenantId(UUID id, UUID tenantId);

	Optional<ClaimEntity> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

	List<ClaimEntity> findByTenantIdAndVersionIdOrderByRoundAsc(UUID tenantId, UUID versionId);

}
