package com.xoxoworld.billing;

import com.xoxoworld.billing.auth.Signature;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Calls the running app the way sitequote will: every request signed with the shared secret. */
public class SignedClient {

	public record Response(int status, String body, Map<String, java.util.List<String>> headers) {
	}

	private final HttpClient http = HttpClient.newHttpClient();

	private final int port;

	private final String secret;

	private Long clock;

	private String rawSignature;

	private String signedPath;

	public SignedClient(int port, String secret) {
		this.port = port;
		this.secret = secret;
	}

	/** Sign with this unix time instead of now. */
	public SignedClient withClock(long ts) {
		this.clock = ts;
		return this;
	}

	/** Send this signature instead of the right one. */
	public SignedClient withRawSignature(String sig) {
		this.rawSignature = sig;
		return this;
	}

	/** Sign as if the request went to this path. */
	public SignedClient signedFor(String path) {
		this.signedPath = path;
		return this;
	}

	public Response post(String path, String json, Map<String, String> headers) {
		return send("POST", path, json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8), headers, json);
	}

	public Response post(String path, String json) {
		return post(path, json, Map.of());
	}

	public Response get(String path) {
		return send("GET", path, new byte[0], Map.of(), null);
	}

	private Response send(String method, String path, byte[] body, Map<String, String> headers, String json) {
		long ts = clock != null ? clock : System.currentTimeMillis() / 1000;
		String sig = rawSignature != null ? rawSignature
				: Signature.sign(secret, ts, method, signedPath != null ? signedPath : path, body);
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.header("X-Billing-Timestamp", Long.toString(ts))
			.header("X-Billing-Signature", sig);
		if (json != null) b.header("Content-Type", "application/json");
		headers.forEach(b::header);
		b.method(method, body.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
		try {
			HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
			return new Response(r.statusCode(), r.body(), r.headers().map());
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

}
