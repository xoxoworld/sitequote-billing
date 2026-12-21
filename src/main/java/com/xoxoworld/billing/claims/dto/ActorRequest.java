package com.xoxoworld.billing.claims.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ActorRequest(@NotNull UUID actorId) {
}
