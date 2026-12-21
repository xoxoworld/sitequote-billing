package com.xoxoworld.billing.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class BillingPropertiesTest {

	@Configuration
	@EnableConfigurationProperties(BillingProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
		.withUserConfiguration(Config.class);

	@Test
	void shortSecretFailsStartup() {
		runner.withPropertyValues("billing.hmac-secret=short").run(ctx -> assertThat(ctx).hasFailed());
	}

	@Test
	void missingSecretFailsStartup() {
		runner.run(ctx -> assertThat(ctx).hasFailed());
	}

	@Test
	void longSecretStarts() {
		runner.withPropertyValues("billing.hmac-secret=" + "x".repeat(32))
			.run(ctx -> assertThat(ctx).hasNotFailed());
	}

}
