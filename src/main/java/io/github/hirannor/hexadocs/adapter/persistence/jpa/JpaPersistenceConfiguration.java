
package io.github.hirannor.hexadocs.adapter.persistence.jpa;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import liquibase.integration.spring.SpringLiquibase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.jpa.autoconfigure.JpaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@ComponentScan
@ConditionalOnProperty(
        value = "adapter.persistence",
        havingValue = "spring-data-jpa"
)
@EnableConfigurationProperties({
        JpaProperties.class,
        DataSourceProperties.class
})
public class JpaPersistenceConfiguration {

    private static final String BUNDLE_INIT_PATH =
            "classpath:adapter/persistence/bundle-init.xml";

    @Bean
    DataSource createDataSource(
            final DataSourceProperties dataSourceProperties) {

        return dataSourceProperties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
    }

    @Bean("liquibaseForPersistence")
    SpringLiquibase initializeDatabaseMigration(
            final DataSource dataSource,
            @Value("${HEXADOCS_LIQUIBASE_CONTEXTS:vector}") final String contexts,
            @Value("${spring.ai.vectorstore.pgvector.dimensions:768}") final int embeddingDimensions) {

        final SpringLiquibase liquibase = new SpringLiquibase();

        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(BUNDLE_INIT_PATH);
        liquibase.setContexts(contexts);
        liquibase.setChangeLogParameters(Map.of("embeddingDimensions", String.valueOf(embeddingDimensions)));

        return liquibase;
    }

    @Bean(name = "entityManagerFactory")
    @DependsOn("liquibaseForPersistence")
    LocalContainerEntityManagerFactoryBean createEntityManagerFactory(
            final DataSource dataSource,
            final JpaProperties jpaProperties) {

        final HibernateJpaVendorAdapter vendorAdapter =
                new HibernateJpaVendorAdapter();

        vendorAdapter.setShowSql(jpaProperties.isShowSql());

        final LocalContainerEntityManagerFactoryBean entityManagerFactory =
                new LocalContainerEntityManagerFactoryBean();

        entityManagerFactory.setDataSource(dataSource);
        entityManagerFactory.setPackagesToScan(
                JpaPersistenceConfiguration.class.getPackageName());
        entityManagerFactory.setJpaVendorAdapter(vendorAdapter);
        entityManagerFactory.setJpaPropertyMap(jpaProperties.getProperties());

        return entityManagerFactory;
    }

    @Bean(name = "transactionManager")
    PlatformTransactionManager createTransactionManager(
            final EntityManagerFactory entityManagerFactory) {

        return new JpaTransactionManager(entityManagerFactory);
    }
}
