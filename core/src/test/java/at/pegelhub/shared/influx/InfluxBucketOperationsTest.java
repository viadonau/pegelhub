package at.pegelhub.shared.influx;

import com.influxdb.client.InfluxDBClientFactory;
import com.influxdb.exceptions.InfluxException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InfluxBucketOperationsTest {

    @Test
    void anUnreachableStoreFailsEveryReadWithAnInfluxException() {
        var database = new DatabaseProperties("http://localhost:1", "org", "bucket", "token");
        try (var client = InfluxDBClientFactory.create(
                database.url(), database.token().toCharArray(), database.org())) {
            var operations = new InfluxBucketOperations(client, database);

            assertThatThrownBy(() -> operations.query("flux")).isInstanceOf(InfluxException.class);
            assertThatThrownBy(() -> operations.queryBounded("flux", 1)).isInstanceOf(InfluxException.class);
        }
    }
}
