package com.xoxoworld.billing.claims;

import static com.xoxoworld.billing.claims.ClaimFixtures.body;
import static com.xoxoworld.billing.claims.ClaimFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.xoxoworld.billing.IntegrationTest;
import com.xoxoworld.billing.SignedClient;
import com.xoxoworld.billing.SignedClient.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class CreateClaimTest extends IntegrationTest {

	private final UUID tenant = UUID.randomUUID();

	private final UUID version = UUID.randomUUID();

	private Response create(String body, String key) {
		return new SignedClient(port, TEST_SECRET).post("/internal/v1/claims", body, Map.of("Idempotency-Key", key));
	}

	private Response create(String body) {
		return create(body, UUID.randomUUID().toString());
	}

	private int claimRows() {
		return jdbc.queryForObject("select count(*) from claims where tenant_id = ?", Integer.class, tenant);
	}

	private static void assertError(Response r, int status, String code) {
		assertThat(r.status()).as(r.body()).isEqualTo(status);
		assertThat(json(r.body()).get("code").asString()).isEqualTo(code);
	}

	@Test
	void createsFirstRound() {
		Response r = create(body(tenant, version, 100, 30));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		JsonNode c = json(r.body());
		assertThat(c.get("round").asInt()).isEqualTo(1);
		assertThat(c.get("status").asString()).isEqualTo("issued");
		assertThat(c.get("amountDue").asLong()).isEqualTo(3_465_000);
		assertThat(c.get("depositDeduction").asLong()).isEqualTo(385_000);
		assertThat(c.get("lines")).hasSize(2);
		assertThat(c.get("lines").get(1).get("thisSupply").asLong()).isEqualTo(3_000_000);
	}

	@Test
	void secondRoundUsesPrior() {
		create(body(tenant, version, 100, 30));
		Response r = create(body(tenant, version, 100, 60));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		assertThat(json(r.body()).get("round").asInt()).isEqualTo(2);
		assertThat(json(r.body()).get("amountDue").asLong()).isEqualTo(2_970_000);
	}

	@Test
	void sameKeySameBodyReplays() {
		Response a = create(body(tenant, version, 100, 30), "key-1");
		Response b = create(body(tenant, version, 100, 30), "key-1");
		assertThat(a.status()).isEqualTo(201);
		assertThat(b.status()).isEqualTo(200);
		assertThat(json(b.body()).get("id")).isEqualTo(json(a.body()).get("id"));
		assertThat(claimRows()).isEqualTo(1);
	}

	@Test
	void sameKeyDifferentBodyIs422() {
		create(body(tenant, version, 100, 30), "key-2");
		assertError(create(body(tenant, version, 100, 60), "key-2"), 422, "idempotency_conflict");
	}

	@Test
	void missingKeyIs400() {
		assertError(new SignedClient(port, TEST_SECRET).post("/internal/v1/claims", body(tenant, version, 100, 30)), 400,
				"invalid_request");
	}

	@Test
	void rejectsOutOfRangeInput() {
		String tooBig = """
				[{"stepId":"%s","name":"a","amount":9007199254740992,"percent":10}]""".formatted(ClaimFixtures.S1);
		assertError(create(body(tenant, version, 9007199254740992L, 0, 9007199254740992L, 0, tooBig)), 400,
				"invalid_request");
		String pct101 = """
				[{"stepId":"%s","name":"a","amount":1000,"percent":101}]""".formatted(ClaimFixtures.S1);
		assertError(create(body(tenant, version, 1000, 100, 1100, 0, pct101)), 400, "invalid_request");
		String dup = """
				[{"stepId":"%s","name":"a","amount":500,"percent":10},{"stepId":"%s","name":"b","amount":500,"percent":10}]"""
			.formatted(ClaimFixtures.S1, ClaimFixtures.S1);
		assertError(create(body(tenant, version, 1000, 100, 1100, 0, dup)), 400, "invalid_request");
		assertError(create(body(tenant, version, 1000, 100, 1100, 0, "[]")), 400, "invalid_request");
		assertError(create(body(tenant, version, 1000, 100, 1100, -1, ClaimFixtures.trades(10, 10))), 400,
				"invalid_request");
		assertThat(claimRows()).isZero();
	}

	@Test
	void missingDepositHeldIs400() {
		String b = body(tenant, version, 100, 30).replace("\"depositHeld\":1155000,", "");
		assertError(create(b), 400, "invalid_request");
	}

	@Test
	void fractionalAmountIs400() {
		String b = body(tenant, version, 100, 30).replace("\"amount\":500000,", "\"amount\":500000.5,");
		assertError(create(b), 400, "invalid_request");
	}

	@Test
	void tradesMustSumToSupply() {
		assertError(create(body(tenant, version, 10_000_000, 1_000_000, 11_000_000, 0, ClaimFixtures.trades(10, 10))), 400,
				"trades_mismatch");
	}

	@Test
	void contractChangeIs409() {
		create(body(tenant, version, 100, 30));
		assertError(create(body(tenant, version, 10_500_000, 1_050_001, 11_550_001, 1_155_000,
				ClaimFixtures.trades(100, 60))), 409, "contract_mismatch");
	}

	@Test
	void percentDropIsNothingToClaim() {
		create(body(tenant, version, 100, 60));
		assertError(create(body(tenant, version, 100, 30)), 400, "nothing_to_claim");
	}

	private List<Response> concurrently(int n, java.util.function.IntFunction<Response> call) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(n);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Response>> futures = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			int k = i;
			futures.add(pool.submit(() -> {
				start.await();
				return call.apply(k);
			}));
		}
		start.countDown();
		List<Response> out = new ArrayList<>();
		for (Future<Response> f : futures) out.add(f.get());
		pool.shutdown();
		return out;
	}

	@Test
	void concurrentDifferentKeysOneWins() throws Exception {
		String b = body(tenant, version, 100, 30);
		List<Response> rs = concurrently(10, i -> create(b, "k-" + i));
		assertThat(rs).filteredOn(r -> r.status() == 201).hasSize(1);
		assertThat(rs).filteredOn(r -> r.status() == 400 && r.body().contains("nothing_to_claim")).hasSize(9);
		assertThat(claimRows()).isEqualTo(1);
	}

	@Test
	void concurrentSameKeyOneRow() throws Exception {
		String b = body(tenant, version, 100, 30);
		List<Response> rs = concurrently(10, i -> create(b, "same-key"));
		assertThat(rs).filteredOn(r -> r.status() == 201).hasSize(1);
		assertThat(rs).filteredOn(r -> r.status() == 200).hasSize(9);
		assertThat(rs).extracting(r -> json(r.body()).get("id").asString()).containsOnly(json(rs.get(0).body()).get("id").asString());
		assertThat(claimRows()).isEqualTo(1);
	}

	@Test
	void tenantsAreIsolated() {
		UUID other = UUID.randomUUID();
		create(body(tenant, version, 100, 30));
		Response r = create(body(other, version, 100, 30));
		assertThat(r.status()).isEqualTo(201);
		assertThat(json(r.body()).get("round").asInt()).isEqualTo(1);
	}

	private java.util.Map<String, Object> contractRow() {
		return jdbc.queryForMap("select contract_total, contract_revision from contracts where tenant_id = ? and version_id = ?",
				tenant, version);
	}

	/** The contract after 골조 grows to 12,000,000. */
	private String grown(int revision, int demolition, int frame) {
		return body(tenant, version, 12_500_000, 1_250_000, 13_750_000, 1_155_000, revision,
				ClaimFixtures.trades(12_000_000, demolition, frame));
	}

	@Test
	void revisionMissingIsZero() {
		assertThat(create(body(tenant, version, 100, 30)).status()).isEqualTo(201);
		Response r = create(body(tenant, version, 10_500_000, 1_050_000, 11_550_000, 1_155_000, 0,
				ClaimFixtures.trades(100, 60)));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		assertThat(json(r.body()).get("round").asInt()).isEqualTo(2);
	}

	@Test
	void higherRevisionAmendsContract() {
		create(body(tenant, version, 100, 30));
		Response r = create(grown(1, 100, 30));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		assertThat(contractRow()).containsEntry("contract_total", 13_750_000L).containsEntry("contract_revision", 1);
	}

	@Test
	void olderRevisionIsStale() {
		create(body(tenant, version, 100, 30));
		create(grown(1, 100, 30));
		assertError(create(body(tenant, version, 100, 60)), 409, "stale_contract");
		assertThat(claimRows()).isEqualTo(2);
	}

	@Test
	void revisionBelowClaimedIs409() {
		create(body(tenant, version, 100, 60));
		assertError(create(body(tenant, version, 5_500_000, 550_000, 6_050_000, 1_155_000, 1,
				ClaimFixtures.trades(5_000_000, 100, 60))), 409, "contract_below_claimed");
		assertThat(contractRow()).containsEntry("contract_total", 11_550_000L).containsEntry("contract_revision", 0);
	}

	@Test
	void reducedTradeClaimsOnlyOtherProgress() {
		create(body(tenant, version, 50, 60));
		Response r = create(body(tenant, version, 8_500_000, 850_000, 9_350_000, 1_155_000, 1,
				ClaimFixtures.trades(8_000_000, 100, 60)));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		JsonNode c = json(r.body());
		assertThat(c.get("lines").get(1).get("thisSupply").asLong()).isZero();
		assertThat(c.get("supply").asLong()).isEqualTo(250_000);
	}

	@Test
	void replayBeatsRevisionCheck() {
		String first = body(tenant, version, 100, 30);
		create(first, "K-replay");
		create(grown(1, 100, 60));
		Response r = create(first, "K-replay");
		assertThat(r.status()).as(r.body()).isEqualTo(200);
		assertThat(json(r.body()).get("round").asInt()).isEqualTo(1);
	}

	@Test
	void finalRoundMatchesAmendedContract() {
		create(body(tenant, version, 100, 30));
		Response r = create(grown(1, 100, 100));
		assertThat(json(r.body()).get("finalRound").asBoolean()).as(r.body()).isTrue();
		var sums = jdbc.queryForMap("""
				select sum(gross) as gross, sum(deposit_deduction) as deduction from claims
				where tenant_id = ? and version_id = ? and status <> 'canceled'""", tenant, version);
		assertThat(((Number) sums.get("gross")).longValue()).isEqualTo(13_750_000);
		assertThat(((Number) sums.get("deduction")).longValue()).isEqualTo(1_155_000);
	}

	@Test
	void depositPaidLateBeyondTheRestOfTheContractStillClaims() {
		// Round 1 claims 7,150,000 gross with no deposit paid. The cut leaves 1,100,000, less than the
		// 1,155,000 paid since: the round deducts what fits, the rest is for sitequote to refund.
		create(body(tenant, version, 10_500_000, 1_050_000, 11_550_000, 0, 0, ClaimFixtures.trades(100, 60)));
		Response r = create(body(tenant, version, 7_500_000, 750_000, 8_250_000, 1_155_000, 1,
				ClaimFixtures.trades(7_000_000, 100, 100)));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		JsonNode c = json(r.body());
		assertThat(c.get("depositDeduction").asLong()).isEqualTo(1_100_000);
		assertThat(c.get("amountDue").asLong()).isZero();
	}

	@Test
	void tradeBelowItsClaimIs409() {
		// The total stays 10,500,000, but 철거 drops below the 500,000 already claimed for it.
		create(body(tenant, version, 100, 60));
		String moved = """
				[{"stepId":"%s","name":"철거","amount":300000,"percent":100},
				 {"stepId":"%s","name":"골조","amount":10200000,"percent":60}]""".formatted(ClaimFixtures.S1,
				ClaimFixtures.S2);
		assertError(create(body(tenant, version, 10_500_000, 1_050_000, 11_550_000, 1_155_000, 1, moved)), 409,
				"contract_below_claimed");
		assertThat(contractRow()).containsEntry("contract_revision", 0);
	}

}
