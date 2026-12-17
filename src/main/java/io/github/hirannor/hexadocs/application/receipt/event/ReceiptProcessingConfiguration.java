package io.github.hirannor.hexadocs.application.receipt.event;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ReceiptProcessingProperties.class)
class ReceiptProcessingConfiguration {
}
