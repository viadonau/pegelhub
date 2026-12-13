package at.pegelhub.connector.persistence;

import at.pegelhub.connector.domain.ConnectorType;
import at.pegelhub.testsupport.JpaIntegrationTestBase;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The enum and the database check {@code ck_connector_type} list the types separately, so they must agree. */
final class ConnectorTypeIntegrationTest extends JpaIntegrationTestBase {
    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @EnumSource(ConnectorType.class)
    void databaseAcceptsEveryConnectorType(ConnectorType type) {
        int inserted = jdbc.update("insert into connector (id, name, type) values (?, ?, ?)",
                UUID.randomUUID(), "Connector", type.value());

        assertThat(inserted).isOne();
    }
}
