package com.xoxoworld.billing.claims;

import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Request bodies in the shape sitequote sends, built around the design doc's example contract. */
final class ClaimFixtures {

	static final JsonMapper JSON = JsonMapper.builder().build();

	static final UUID S1 = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

	static final UUID S2 = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

	static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-00000000ac70");

	private ClaimFixtures() {
	}

	static String body(UUID tenant, UUID version, long total, int demolition, int frame) {
		return body(tenant, version, 10_500_000, 1_050_000, total, 1_155_000, trades(demolition, frame));
	}

	static String body(UUID tenant, UUID version, int demolition, int frame) {
		return body(tenant, version, 11_550_000, demolition, frame);
	}

	static String trades(int demolition, int frame) {
		return """
				[{"stepId":"%s","name":"철거","amount":500000,"percent":%d},
				 {"stepId":"%s","name":"골조","amount":10000000,"percent":%d}]""".formatted(S1, demolition, S2, frame);
	}

	static String body(UUID tenant, UUID version, long supply, long vat, long total, long depositHeld, String trades) {
		return """
				{"tenantId":"%s","versionId":"%s","actorId":"%s",
				 "contract":{"supply":%d,"vat":%d,"total":%d},
				 "depositHeld":%d,"trades":%s}""".formatted(tenant, version, ACTOR, supply, vat, total, depositHeld,
				trades);
	}

	/** 철거 500,000 and 골조 at {@code frameAmount}: the trades after a contract change. */
	static String trades(long frameAmount, int demolition, int frame) {
		return """
				[{"stepId":"%s","name":"철거","amount":500000,"percent":%d},
				 {"stepId":"%s","name":"골조","amount":%d,"percent":%d}]""".formatted(S1, demolition, S2, frameAmount, frame);
	}

	/** A body whose contract carries a revision (stage 11). */
	static String body(UUID tenant, UUID version, long supply, long vat, long total, long depositHeld, int revision,
			String trades) {
		return """
				{"tenantId":"%s","versionId":"%s","actorId":"%s",
				 "contract":{"supply":%d,"vat":%d,"total":%d,"revision":%d},
				 "depositHeld":%d,"trades":%s}""".formatted(tenant, version, ACTOR, supply, vat, total, revision,
				depositHeld, trades);
	}

	static JsonNode json(String body) {
		return JSON.readTree(body);
	}

}
