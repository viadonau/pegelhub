-- Must allow every ConnectorType value; ConnectorTypeIntegrationTest checks this.
alter table connector drop constraint ck_connector_type;
alter table connector add constraint ck_connector_type
    check (type in ('ftp', 'tstp', 'iec', 'icc', 'ma', 'mqtt', 'other', 'internal'));
