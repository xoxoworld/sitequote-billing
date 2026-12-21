package com.xoxoworld.billing.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.UUID;

/** One accepted quote version. Claims for the version lock this row first. */
@Entity
@Table(name = "contracts")
@IdClass(ContractEntity.Key.class)
public class ContractEntity {

	public record Key(UUID tenantId, UUID versionId) implements Serializable {

		public Key() {
			this(null, null);
		}

	}

	@Id
	@Column(name = "tenant_id")
	private UUID tenantId;

	@Id
	@Column(name = "version_id")
	private UUID versionId;

	@Column(name = "contract_supply")
	private long supply;

	@Column(name = "contract_vat")
	private long vat;

	@Column(name = "contract_total")
	private long total;

	@Column(name = "contract_revision")
	private int revision;

	protected ContractEntity() {
	}

	public long supply() {
		return supply;
	}

	public long vat() {
		return vat;
	}

	public long total() {
		return total;
	}

	public int revision() {
		return revision;
	}

	/** sitequote accepted a contract change: later claims use these amounts. */
	public void amend(long supply, long vat, long total, int revision) {
		this.supply = supply;
		this.vat = vat;
		this.total = total;
		this.revision = revision;
	}

}
