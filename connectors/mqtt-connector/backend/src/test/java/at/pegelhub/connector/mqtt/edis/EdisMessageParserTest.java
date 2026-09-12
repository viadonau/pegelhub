package at.pegelhub.connector.mqtt.edis;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class EdisMessageParserTest {

  private final EdisMessageParser parser =
      new EdisMessageParser(new ObjectMapper().registerModule(new JavaTimeModule()));

  @Nested
  class ValidPayloads {

    @Test
    void parsesFullMessage() {
      String payload =
          """
              {
                "uuid": "824a046b-9ca3-4db8-993d-e755122854e0",
                "number": "10046105",
                "shortname": "INGOLSTADT LUITPOLDSTRASSE",
                "state": "Deutschland",
                "region": "Bayern",
                "agency": "Wasserwirtschaftsamt Ingolstadt",
                "water": { "shortname": "DONAU" },
                "timeseries": {
                  "uuid": "31a7ad12-f86c-41af-9a12-4501c49e2f2d",
                  "shortname": "W",
                  "longname": "Wasserstand",
                  "unit": "cm",
                  "equidistance": 15.0,
                  "measurement": {
                    "timestamp": "2026-05-22T08:30:00+02:00",
                    "value": 153.0
                  }
                }
              }
              """;

      Optional<EdisMessage> result = parser.parse(payload.getBytes(StandardCharsets.UTF_8));

      assertThat(result).isPresent();
      EdisMessage message = result.get();
      assertThat(message.uuid()).isEqualTo("824a046b-9ca3-4db8-993d-e755122854e0");
      assertThat(message.number()).isEqualTo("10046105");
      assertThat(message.shortname()).isEqualTo("INGOLSTADT LUITPOLDSTRASSE");
      assertThat(message.water().shortname()).isEqualTo("DONAU");
      assertThat(message.timeseries().shortname()).isEqualTo("W");
      assertThat(message.timeseries().longname()).isEqualTo("Wasserstand");
      assertThat(message.timeseries().unit()).isEqualTo("cm");
      assertThat(message.timeseries().equidistance()).isEqualTo(15.0);
      assertThat(message.timeseries().measurement().value()).isEqualTo(153.0);
      assertThat(message.timeseries().measurement().timestamp())
          .isEqualTo(OffsetDateTime.parse("2026-05-22T08:30:00+02:00"));
    }

    @Test
    void ignoresUnknownFieldsAtAllLevels() {
      String payload =
          """
              {
                "uuid": "station-id",
                "shortname": "TESTSTATION",
                "unknownTopLevel": "ignored",
                "water": { "shortname": "DONAU", "unknownWaterField": "ignored" },
                "timeseries": {
                  "shortname": "W",
                  "longname": "Wasserstand",
                  "unit": "cm",
                  "unknownTimeseriesField": "ignored",
                  "measurement": {
                    "timestamp": "2026-05-22T08:30:00+02:00",
                    "value": 153.0,
                    "unknownMeasurementField": "ignored"
                  }
                }
              }
              """;

      Optional<EdisMessage> result = parser.parse(payload.getBytes(StandardCharsets.UTF_8));

      assertThat(result).isPresent();
      assertThat(result.get().shortname()).isEqualTo("TESTSTATION");
      assertThat(result.get().timeseries().measurement().value()).isEqualTo(153.0);
    }

    @Test
    void toleratesAbsentWaterField() {
      String payload =
          """
              {
                "uuid": "station-id",
                "shortname": "TESTSTATION",
                "timeseries": {
                  "shortname": "W",
                  "longname": "Wasserstand",
                  "unit": "cm",
                  "measurement": { "timestamp": "2026-05-22T08:30:00+02:00", "value": 153.0 }
                }
              }
              """;

      Optional<EdisMessage> result = parser.parse(payload.getBytes(StandardCharsets.UTF_8));

      assertThat(result).isPresent();
      assertThat(result.get().water()).isNull();
    }

    @Test
    void toleratesAbsentTimeseriesField() {
      String payload =
          """
              {
                "uuid": "station-id",
                "shortname": "TESTSTATION"
              }
              """;

      Optional<EdisMessage> result = parser.parse(payload.getBytes(StandardCharsets.UTF_8));

      assertThat(result).isPresent();
      assertThat(result.get().timeseries()).isNull();
    }

    @Test
    void toleratesAbsentMeasurementField() {
      String payload =
          """
              {
                "uuid": "station-id",
                "timeseries": {
                  "shortname": "W",
                  "longname": "Wasserstand",
                  "unit": "cm"
                }
              }
              """;

      Optional<EdisMessage> result = parser.parse(payload.getBytes(StandardCharsets.UTF_8));

      assertThat(result).isPresent();
      assertThat(result.get().timeseries().measurement()).isNull();
    }
  }

  @Nested
  class InvalidPayloads {

    @Test
    void returnsEmptyForNullPayload() {
      assertThat(parser.parse(null)).isEmpty();
    }

    @Test
    void returnsEmptyForEmptyPayload() {
      assertThat(parser.parse(new byte[0])).isEmpty();
    }

    @Test
    void returnsEmptyForBinaryPayload() {
      assertThat(parser.parse(new byte[] {0x00, 0x01, 0x02, 0x03})).isEmpty();
    }

    @Test
    void returnsEmptyForPlainTextPayload() {
      assertThat(parser.parse("not-json".getBytes(StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    void returnsEmptyForJsonArray() {
      assertThat(parser.parse("[1, 2, 3]".getBytes(StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    void returnsEmptyForMalformedJson() {
      String payload =
          """
              {
                "uuid": "station-id",
                "timeseries":
              }
              """;

      assertThat(parser.parse(payload.getBytes(StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    void returnsEmptyForUnparsableTimestamp() {
      String payload =
          """
              {
                "uuid": "station-id",
                "timeseries": {
                  "shortname": "W",
                  "longname": "Wasserstand",
                  "unit": "cm",
                  "measurement": { "timestamp": "not-a-timestamp", "value": 153.0 }
                }
              }
              """;

      assertThat(parser.parse(payload.getBytes(StandardCharsets.UTF_8))).isEmpty();
    }
  }
}
