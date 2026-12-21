package com.xoxoworld.billing.auth;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoint behind the signature filter. */
@RestController
class TestEchoController {

	@PostMapping("/internal/v1/_echo")
	String echo(@RequestBody String body) {
		return body;
	}

}
