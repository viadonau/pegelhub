-- Writers that run inside Core, such as QA profiles, are connectors of type internal without a
-- Keycloak client. Interim model until all writers share one source table; see ADR 0013.
alter table connector drop constraint ck_connector_type;
alter table connector add constraint ck_connector_type
    check (type in ('ftp', 'tstp', 'iec', 'icc', 'ma', 'other', 'internal'));
