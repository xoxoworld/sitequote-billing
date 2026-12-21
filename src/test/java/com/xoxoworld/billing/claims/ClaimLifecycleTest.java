package com.xoxoworld.billing.claims;

import static com.xoxoworld.billing.claims.ClaimFixtures.ACTOR;
import static com.xoxoworld.billing.claims.ClaimFixtures.body;
import static com.xoxoworld.billing.claims.ClaimFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.xoxoworld.billing.IntegrationTest;
import com.xoxoworld.billing.SignedClient;
import com.xoxoworld.billing.SignedClient.Response;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ClaimLifecycleTest extends IntegrationTest {

	private final UUID tenant = UUID.randomUUID();

	private final UUID version = UUID.randomUUID();

	private SignedClient client() {
		return new SignedClient(port, TEST_SECRET);
	}

	private String create(UUID t, UUID v, int demolition, int frame) {
		Response r = client().post("/internal/v1/claims", body(t, v, demolition, frame),
				Map.of("Idempotency-Key", UUID.randomUUID().toString()));
		assertThat(r.status()).as(r.body()).isEqualTo(201);
		return json(r.body()).get("id").asString();
	}

	private JsonNode list(UUID t, UUID v) {
		Response r = client().get("/internal/v1/tenants/" + t + "/versions/" + v + "/claims");
		assertThat(r.status()).as(r.body()).isEqualTo(200);
		return json(r.body());
	}

	private Response paid(UUID t, String id) {
		return client().post("/internal/v1/tenants/" + t + "/claims/" + id + "/paid", "{\"actorId\":\"" + ACTOR + "\"}");
	}

	private Response cancel(UUID t, String id) {
		return client().post("/internal/v1/tenants/" + t + "/claims/" + id + "/cancel",
				"{\"actorId\":\"" + ACTOR + "\",\"reason\":\"금액 재확인\"}");
	}

	@Test
	void listsWithSummary() {
		create(tenant, version, 100, 30);
		create(tenant, version, 100, 60);
		JsonNode l = list(tenant, version);
		assertThat(l.get("claims")).hasSize(2);
		JsonNode s = l.get("summary");
		assertThat(s.get("contractTotal").asLong()).isEqualTo(11_550_000);
		assertThat(s.get("claimedGross").asLong()).isEqualTo(7_150_000);
		assertThat(s.get("remainingContract").asLong()).isEqualTo(4_400_000);
		assertThat(s.get("paidAmount").asLong()).isZero();
		assertThat(s.get("depositHeld").asLong()).isEqualTo(1_155_000);
		assertThat(s.get("remainingDeposit").asLong()).isEqualTo(1_155_000 - 385_000 - 330_000);
	}

	@Test
	void emptyVersionListsNothing() {
		JsonNode l = list(tenant, version);
		assertThat(l.get("summary").isNull()).isTrue();
		assertThat(l.get("claims")).isEmpty();
	}

	@Test
	void markPaid() {
		String id = create(tenant, version, 100, 30);
		Response r = paid(tenant, id);
		assertThat(r.status()).as(r.body()).isEqualTo(200);
		assertThat(json(r.body()).get("status").asString()).isEqualTo("paid");
		assertThat(paid(tenant, id).status()).isEqualTo(200);
		assertThat(list(tenant, version).get("summary").get("paidAmount").asLong()).isEqualTo(3_465_000);
	}

	@Test
	void cancelLatestOnly() {
		String first = create(tenant, version, 100, 30);
		String second = create(tenant, version, 100, 60);
		Response r = cancel(tenant, first);
		assertThat(r.status()).isEqualTo(409);
		assertThat(json(r.body()).get("code").asString()).isEqualTo("not_latest");
		Response ok = cancel(tenant, second);
		assertThat(ok.status()).as(ok.body()).isEqualTo(200);
		assertThat(json(ok.body()).get("status").asString()).isEqualTo("canceled");
		assertThat(json(ok.body()).get("cancelReason").asString()).isEqualTo("금액 재확인");
		assertThat(cancel(tenant, second).status()).isEqualTo(200);
	}

	@Test
	void cancelPaidIs409() {
		String id = create(tenant, version, 100, 30);
		paid(tenant, id);
		Response r = cancel(tenant, id);
		assertThat(r.status()).isEqualTo(409);
		assertThat(json(r.body()).get("code").asString()).isEqualTo("invalid_state");
	}

	@Test
	void payCanceledIs409() {
		String id = create(tenant, version, 100, 30);
		cancel(tenant, id);
		Response r = paid(tenant, id);
		assertThat(r.status()).isEqualTo(409);
		assertThat(json(r.body()).get("code").asString()).isEqualTo("invalid_state");
	}

	@Test
	void roundAfterCancelReusesAmount() {
		create(tenant, version, 100, 30);
		String second = create(tenant, version, 100, 60);
		cancel(tenant, second);
		Response r = client().post("/internal/v1/claims", body(tenant, version, 100, 60),
				Map.of("Idempotency-Key", UUID.randomUUID().toString()));
		assertThat(json(r.body()).get("round").asInt()).isEqualTo(3);
		assertThat(json(r.body()).get("amountDue").asLong()).isEqualTo(2_970_000);
	}

	@Test
	void otherTenantIs404() {
		String id = create(tenant, version, 100, 30);
		UUID other = UUID.randomUUID();
		assertThat(paid(other, id).status()).isEqualTo(404);
		assertThat(cancel(other, id).status()).isEqualTo(404);
		assertThat(json(paid(other, id).body()).get("code").asString()).isEqualTo("not_found");
	}

	@Test
	void resetDeletesOnlyListedVersions() {
		UUID v2 = UUID.randomUUID();
		create(tenant, version, 100, 30);
		create(tenant, v2, 100, 30);
		Response r = client().post("/internal/v1/tenants/" + tenant + "/reset", "{\"versionIds\":[\"" + version + "\"]}");
		assertThat(r.status()).isEqualTo(204);
		assertThat(list(tenant, version).get("claims")).isEmpty();
		assertThat(list(tenant, v2).get("claims")).hasSize(1);
	}

	@Test
	void resetNeedsVersions() {
		assertThat(client().post("/internal/v1/tenants/" + tenant + "/reset", "{\"versionIds\":[]}").status()).isEqualTo(400);
	}

}
