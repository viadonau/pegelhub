package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.CoreAuthentication;
import at.pegelhub.lib.config.CoreConnection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configuration properties for Pegelhub Core API access. */
@Validated
@ConfigurationProperties(prefix = "pegelhub.core")
public record PegelhubCoreProperties(
    @NotBlank String baseUrl,
    @Valid @NotNull Authentication authentication,
    @NotEmpty Map<@NotBlank String, @NotNull UUID> timeSeriesMappings) {

  public PegelhubCoreProperties {
    requireHttpUrl(baseUrl);
    if (authentication == null || timeSeriesMappings == null || timeSeriesMappings.isEmpty()) {
      throw new IllegalArgumentException("Core authentication and time-series mappings are required");
    }
    for (var entry : timeSeriesMappings.entrySet()) {
      if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
        throw new IllegalArgumentException("Each mapping needs an EDIS identifier and Core UUID");
      }
    }
    timeSeriesMappings = Map.copyOf(timeSeriesMappings);
  }

  /** OAuth2 client-credentials configuration. */
  public record Authentication(
      @NotBlank String tokenUrl, @NotBlank String clientId, @NotBlank String clientSecret) {
    public Authentication {
      requireHttpUrl(tokenUrl);
      at.pegelhub.lib.config.ConfigValidation.requireText(clientId, "authentication.clientId");
    }
  }

  private static void requireHttpUrl(String value) {
    if (value == null) throw new IllegalArgumentException("HTTP URL is required");
    URI uri = URI.create(value);
    if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
        || uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
        || uri.getQuery() != null) {
      throw new IllegalArgumentException("A valid HTTP(S) URL without embedded credentials is required");
    }
  }

  /** Returns the shared-library connection model. */
  public CoreConnection connection() {
    try {
      return new CoreConnection(
          URI.create(baseUrl).toURL(),
          new CoreAuthentication(
              authentication.tokenUrl(), authentication.clientId(), authentication.clientSecret()));
    } catch (Exception exception) {
      throw new IllegalArgumentException("pegelhub.core.base-url must be a valid URL", exception);
    }
  }

  /** Resolves one EDIS time-series identifier to its PegelHub time series. */
  public UUID coreTimeSeriesId(String externalTimeSeriesId) {
    UUID result = timeSeriesMappings.get(externalTimeSeriesId);
    if (result == null) {
      throw new IllegalArgumentException(
          "No PegelHub mapping configured for EDIS time series " + externalTimeSeriesId);
    }
    return result;
  }
}
