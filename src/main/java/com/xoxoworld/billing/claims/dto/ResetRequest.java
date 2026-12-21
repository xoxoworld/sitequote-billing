package com.xoxoworld.billing.claims.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** The versions the sitequote demo reset deleted; claims of versions it keeps stay. */
public record ResetRequest(@NotEmpty @Size(max = 500) List<@NotNull UUID> versionIds) {
}
