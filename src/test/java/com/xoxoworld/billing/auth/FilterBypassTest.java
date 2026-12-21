package com.xoxoworld.billing.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.xoxoworld.billing.IntegrationTest;
import com.xoxoworld.billing.SignedClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

/** Review finding: odd spellings of /internal must not skip the signature check. */
class FilterBypassTest extends IntegrationTest {

	private int unsignedPost(String rawPath) throws Exception {
		HttpRequest r = HttpRequest.newBuilder(URI.create("http://localhost:" + port + rawPath))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("{\"versionIds\":[\"00000000-0000-0000-0000-000000000001\"]}"))
			.build();
		return HttpClient.newHttpClient().send(r, HttpResponse.BodyHandlers.ofString()).statusCode();
	}

	@Test
	void encodedPathIsNotUnsignedAccess() throws Exception {
		assertThat(unsignedPost("/%69nternal/v1/tenants/00000000-0000-0000-0000-000000000002/reset")).isEqualTo(401);
	}

	@Test
	void matrixParamPathIsNotUnsignedAccess() throws Exception {
		assertThat(unsignedPost("/internal;x/v1/tenants/00000000-0000-0000-0000-000000000002/reset")).isEqualTo(401);
	}

	@Test
	void largestValidRequestIsNotTooLarge() {
		StringBuilder trades = new StringBuilder("[");
		String name = "가".repeat(100);
		for (int i = 0; i < 200; i++) {
			if (i > 0) trades.append(',');
			trades.append("{\"stepId\":\"00000000-0000-0000-0000-%012d\",\"name\":\"%s\",\"amount\":1,\"percent\":0}"
				.formatted(i, name));
		}
		trades.append(']');
		String body = """
				{"tenantId":"00000000-0000-0000-0000-000000000003","versionId":"00000000-0000-0000-0000-000000000004",
				 "actorId":"00000000-0000-0000-0000-000000000005","contract":{"supply":200,"vat":20,"total":220},
				 "depositHeld":0,"trades":%s}""".formatted(trades);
		SignedClient.Response r = new SignedClient(port, TEST_SECRET).post("/internal/v1/claims", body,
				java.util.Map.of("Idempotency-Key", "big"));
		assertThat(r.status()).as(r.body()).isNotEqualTo(413);
	}

}
