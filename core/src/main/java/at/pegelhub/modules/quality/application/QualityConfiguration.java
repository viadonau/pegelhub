package at.pegelhub.modules.quality.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** QA uses Spring Boot's default scheduler, whose single thread runs {@link QualityWorker}. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(QualityProperties.class)
public class QualityConfiguration {
}
