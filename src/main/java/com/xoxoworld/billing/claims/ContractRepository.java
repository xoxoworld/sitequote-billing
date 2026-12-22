package com.xoxoworld.billing.claims;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ContractRepository extends JpaRepository<ContractEntity, ContractEntity.Key> {

	/** Creates the contract row unless it exists; two first claims racing both succeed here. */
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into contracts(tenant_id, version_id, contract_supply, contract_vat, contract_total, contract_revision)
			values (:tenantId, :versionId, :supply, :vat, :total, :revision) on conflict do nothing""")
	void insertIfAbsent(UUID tenantId, UUID versionId, long supply, long vat, long total, int revision);

	/** {@code select … for update}: claims for one version run one at a time. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from ContractEntity c where c.tenantId = :tenantId and c.versionId = :versionId")
	Optional<ContractEntity> lock(UUID tenantId, UUID versionId);

	/** Deletes the versions' contracts; their claims and lines go with them (on delete cascade). */
	@Modifying
	@Query(nativeQuery = true, value = "delete from contracts where tenant_id = :tenantId and version_id in (:versionIds)")
	void deleteVersions(UUID tenantId, List<UUID> versionIds);

}
