package com.xoxoworld.billing.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signature sitequote puts on every internal request:
 * {@code hex(HMAC-SHA256(secret, ts \n METHOD \n path \n hex(sha256(body))))}.
 */
public final class Signature {

	private Signature() {
	}

	public static String sign(String secret, long ts, String method, String path, byte[] body) {
		try {
			String bodyHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
			String canonical = ts + "\n" + method + "\n" + path + "\n" + bodyHash;
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Constant-time comparison, so timing does not reveal how much of a forged signature was right. */
	public static boolean matches(String expectedHex, String givenHex) {
		if (givenHex == null) return false;
		return MessageDigest.isEqual(expectedHex.getBytes(StandardCharsets.US_ASCII),
				givenHex.getBytes(StandardCharsets.US_ASCII));
	}

}
