-- One row per accepted quote version; claims for the version lock this row.
create table contracts (
  tenant_id uuid not null,
  version_id uuid not null,
  contract_supply bigint not null check (contract_supply >= 0),
  contract_vat bigint not null check (contract_vat >= 0),
  contract_total bigint not null check (contract_total = contract_supply + contract_vat),
  created_at timestamptz not null default now(),
  primary key (tenant_id, version_id)
);

create table claims (
  id uuid primary key,
  tenant_id uuid not null,
  version_id uuid not null,
  round int not null check (round >= 1),
  status text not null check (status in ('issued', 'paid', 'canceled')),
  supply bigint not null check (supply > 0),
  vat bigint not null check (vat >= 0),
  gross bigint not null check (gross = supply + vat),
  deposit_deduction bigint not null check (deposit_deduction >= 0),
  amount_due bigint not null check (amount_due = gross - deposit_deduction and amount_due >= 0),
  deposit_held_at_claim bigint not null check (deposit_held_at_claim >= 0),
  final_round boolean not null,
  idempotency_key text not null,
  request_hash text not null,
  created_by uuid not null,
  created_at timestamptz not null default now(),
  paid_at timestamptz,
  paid_by uuid,
  canceled_at timestamptz,
  canceled_by uuid,
  cancel_reason text,
  foreign key (tenant_id, version_id) references contracts on delete cascade,
  unique (tenant_id, version_id, round),
  unique (tenant_id, idempotency_key)
);

create table claim_lines (
  claim_id uuid not null references claims on delete cascade,
  position int not null,
  step_id uuid not null,
  trade_name text not null,
  trade_amount bigint not null check (trade_amount > 0),
  percent int not null check (percent between 0 and 100),
  cumulative_supply bigint not null check (cumulative_supply >= 0),
  this_supply bigint not null,
  primary key (claim_id, position)
);
