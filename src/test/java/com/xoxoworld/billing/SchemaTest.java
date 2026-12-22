package com.xoxoworld.billing;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class SchemaTest extends IntegrationTest {

	private static final UUID A = UUID.randomUUID();

	private void insertContract(UUID t, UUID v, long supply, long vat, long total) {
		jdbc.update("insert into contracts(tenant_id, version_id, contract_supply, contract_vat, contract_total) values (?, ?, ?, ?, ?)",
				t, v, supply, vat, total);
	}

	private void insertClaim(UUID t, UUID v, int round, long supply, long vat, long gross, String key) {
		jdbc.update("""
				insert into claims(id, tenant_id, version_id, round, status, supply, vat, gross, deposit_deduction,
				  amount_due, deposit_held_at_claim, final_round, idempotency_key, request_hash, created_by)
				values (gen_random_uuid(), ?, ?, ?, 'issued', ?, ?, ?, 0, ?, 0, false, ?, 'h', ?)""",
				t, v, round, supply, vat, gross, gross, key, A);
	}

	@Test
	void claimAmountsMustAddUp() {
		UUID t = UUID.randomUUID(), v = UUID.randomUUID();
		insertContract(t, v, 1000, 100, 1100);
		assertThatThrownBy(() -> insertClaim(t, v, 1, 100, 10, 111, "k"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void roundIsUniquePerVersion() {
		UUID t = UUID.randomUUID(), v = UUID.randomUUID();
		insertContract(t, v, 1000, 100, 1100);
		insertClaim(t, v, 1, 100, 10, 110, "k1");
		assertThatThrownBy(() -> insertClaim(t, v, 1, 100, 10, 110, "k2"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void idempotencyKeyIsUniquePerTenant() {
		UUID t = UUID.randomUUID(), t2 = UUID.randomUUID(), v = UUID.randomUUID();
		insertContract(t, v, 1000, 100, 1100);
		insertContract(t2, v, 1000, 100, 1100);
		insertClaim(t, v, 1, 100, 10, 110, "same");
		assertThatThrownBy(() -> insertClaim(t, v, 2, 100, 10, 110, "same"))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThatNoException().isThrownBy(() -> insertClaim(t2, v, 1, 100, 10, 110, "same"));
	}

	@Test
	void revisionMustBeNonNegative() {
		UUID t = UUID.randomUUID(), v = UUID.randomUUID();
		insertContract(t, v, 1000, 100, 1100);
		assertThatThrownBy(() -> jdbc.update("update contracts set contract_revision = -1 where tenant_id = ?", t))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

}
