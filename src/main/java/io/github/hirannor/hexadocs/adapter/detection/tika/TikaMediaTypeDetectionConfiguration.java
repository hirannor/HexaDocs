package io.github.hirannor.hexadocs.adapter.detection.tika;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@ComponentScan
@ConditionalOnProperty(value = "adapter.detection",
        havingValue = "tika")
public class TikaMediaTypeDetectionConfiguration {
}
