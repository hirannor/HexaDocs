
package io.github.hirannor.hexadocs;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfiguration;
import io.github.hirannor.hexadocs.adapter.classification.RuleBasedQueryClassifierConfiguration;
import io.github.hirannor.hexadocs.adapter.chunking.nlp.NlpTextChunkerConfiguration;
import io.github.hirannor.hexadocs.adapter.detection.tika.TikaMediaTypeDetectionConfiguration;
import io.github.hirannor.hexadocs.adapter.extraction.image.ImageTextExtractionConfiguration;
import io.github.hirannor.hexadocs.adapter.extraction.pdf.HybridPdfTextExtractionConfiguration;
import io.github.hirannor.hexadocs.adapter.file.localfilesystem.LocalFileSystemDocumentStorageConfiguration;
import io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit.RabbitMqMessagingConfiguration;
import io.github.hirannor.hexadocs.adapter.ocr.tesseract.TesseractOcrConfiguration;
import io.github.hirannor.hexadocs.adapter.persistence.jpa.JpaPersistenceConfiguration;
import io.github.hirannor.hexadocs.adapter.web.gui.GuiConfiguration;
import io.github.hirannor.hexadocs.adapter.web.rest.RestConfiguration;
import io.github.hirannor.hexadocs.adapter.web.websocket.WebSocketConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;

@Import({
        RestConfiguration.class,
        JpaPersistenceConfiguration.class,
        SpringAiConfiguration.class,
        RabbitMqMessagingConfiguration.class,
        TikaMediaTypeDetectionConfiguration.class,
        HybridPdfTextExtractionConfiguration.class,
        ImageTextExtractionConfiguration.class,
        TesseractOcrConfiguration.class,
        NlpTextChunkerConfiguration.class,
        LocalFileSystemDocumentStorageConfiguration.class,
        WebSocketConfiguration.class,
        GuiConfiguration.class,
        RuleBasedQueryClassifierConfiguration.class
})
@SpringBootApplication(
        proxyBeanMethods = false,
        exclude = {
                LiquibaseAutoConfiguration.class,
                DataSourceAutoConfiguration.class,
                HibernateJpaAutoConfiguration.class
        }
)
@ComponentScan(excludeFilters = {
        @ComponentScan.Filter(
                type = FilterType.REGEX,
                pattern = "io\\.github\\.hirannor\\.hexadocs\\.adapter\\..*"
        )
})
public class HexaDocsApplication {

    public static void main(String[] args) {
        SpringApplication.run(HexaDocsApplication.class, args);
    }
}
