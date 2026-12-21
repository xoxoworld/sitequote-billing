package com.xoxoworld.billing.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SignatureTest {

	@Test
	void knownVector() {
		// printf '1700000000\nPOST\n/internal/v1/claims\n<sha256("{}")>' | openssl dgst -sha256 -hmac kkk…(32)
		assertThat(Signature.sign("k".repeat(32), 1700000000L, "POST", "/internal/v1/claims", "{}".getBytes()))
			.isEqualTo("8d8f7ae8c5619e62828c1af0f29f04b31ff9bd493b254b33950a56194912902c");
	}

	@Test
	void matchesComparesWholeValue() {
		assertThat(Signature.matches("abcd", "abcd")).isTrue();
		assertThat(Signature.matches("abcd", "abce")).isFalse();
		assertThat(Signature.matches("abcd", "abc")).isFalse();
		assertThat(Signature.matches("abcd", null)).isFalse();
	}

}
