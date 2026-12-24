package com.xoxoworld.billing.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.xoxoworld.billing.IntegrationTest;
import com.xoxoworld.billing.SignedClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HmacAuthFilterTest extends IntegrationTest {

	private SignedClient client() {
		return new SignedClient(port, TEST_SECRET);
	}

	private HttpResponse<String> unsigned(String method, String path, Map<String, String> headers) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
		headers.forEach(b::header);
		b.method(method, method.equals("GET") ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString("{}"));
		return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
	}

	@Test
	void validSignaturePasses() {
		SignedClient.Response r = client().post("/internal/v1/_echo", "{\"a\":1}");
		assertThat(r.status()).isEqualTo(200);
		assertThat(r.body()).isEqualTo("{\"a\":1}");
	}

	@Test
	void missingHeadersIs401() throws Exception {
		HttpResponse<String> r = unsigned("POST", "/internal/v1/_echo", Map.of("Content-Type", "application/json"));
		assertThat(r.statusCode()).isEqualTo(401);
		assertThat(r.body()).contains("\"code\":\"unauthorized\"");
	}

	@Test
	void tamperedBodyIs401() {
		String sigForOther = Signature.sign(TEST_SECRET, System.currentTimeMillis() / 1000, "POST", "/internal/v1/_echo",
				"{\"a\":1}".getBytes());
		assertThat(client().withRawSignature(sigForOther).post("/internal/v1/_echo", "{\"a\":2}").status()).isEqualTo(401);
	}

	@Test
	void otherPathIs401() {
		assertThat(client().signedFor("/internal/v1/claims").post("/internal/v1/_echo", "{}").status()).isEqualTo(401);
	}

	@Test
	void staleTimestampIs401() {
		assertThat(client().withClock(System.currentTimeMillis() / 1000 - 301).post("/internal/v1/_echo", "{}").status())
			.isEqualTo(401);
	}

	@Test
	void wrongSecretIs401() {
		assertThat(new SignedClient(port, "z".repeat(40)).post("/internal/v1/_echo", "{}").status()).isEqualTo(401);
	}

	@Test
	void healthNeedsNoSignature() throws Exception {
		HttpResponse<String> r = unsigned("GET", "/actuator/health", Map.of());
		assertThat(r.statusCode()).isEqualTo(200);
		assertThat(r.body()).contains("UP");
	}

	@Test
	void springs4xxKeepTheirStatus() {
		assertThat(client().get("/internal/v1/nope").status()).isEqualTo(404);
		SignedClient.Response get = client().get("/internal/v1/claims");
		assertThat(get.status()).isEqualTo(405);
		assertThat(get.headers().get("allow")).containsExactly("POST");
		SignedClient.Response r = client().post("/internal/v1/claims", null, Map.of("Content-Type", "text/plain"));
		assertThat(r.status()).isEqualTo(415);
		assertThat(r.body()).contains("\"code\":\"invalid_request\"");
	}

	@Test
	void echoesRequestId() {
		SignedClient.Response ok = client().post("/internal/v1/_echo", "{}", Map.of("X-Request-Id", "abc-123"));
		assertThat(ok.headers().get("x-request-id")).containsExactly("abc-123");
		SignedClient.Response bad = client().post("/internal/v1/_echo", "{}", Map.of("X-Request-Id", "no spaces allowed"));
		assertThat(bad.headers().get("x-request-id").getFirst()).matches("[0-9a-f-]{36}");
	}

}
