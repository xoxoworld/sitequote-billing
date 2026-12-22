-- Stage 11: the contract revision a claim was computed for. A higher revision replaces the amounts.
alter table contracts add column contract_revision int not null default 0 check (contract_revision >= 0);
