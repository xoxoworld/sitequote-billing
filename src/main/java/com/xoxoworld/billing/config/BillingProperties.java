package com.xoxoworld.billing.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The shared secret sitequote signs internal requests with. The app refuses to start without it. */
@Validated
@ConfigurationProperties("billing")
public record BillingProperties(@NotBlank @Size(min = 32) String hmacSecret) {
}
