package at.pegelhub.connector.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

import static java.util.Objects.requireNonNull;

/** The kind of connector. The database check {@code ck_connector_type} must allow every value. */
public enum ConnectorType {
    FTP("ftp"),
    TSTP("tstp"),
    IEC("iec"),
    ICC("icc"),
    MA("ma"),
    MQTT("mqtt"),
    OTHER("other"),
    /** Runs inside Core, such as a QA profile; it has no Keycloak client and never writes over HTTP. */
    INTERNAL("internal");

    private final String value;

    ConnectorType(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    @JsonCreator
    public static ConnectorType from(String value) {
        requireNonNull(value, "type must not be null");
        for (ConnectorType type : values()) {
            if (type.value.equals(value.trim().toLowerCase(Locale.ROOT))) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown connector type: " + value);
    }
}
