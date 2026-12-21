package com.bofa.corebanking.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Stops start-up when the datasource credentials were not supplied by the environment.
 * Only the local in-memory H2 database may run without them.
 */
@Configuration
public class DatasourceCredentialsCheck {

    static final String LOCAL_URL_PREFIX = "jdbc:h2:mem:";

    @Bean
    public static BeanFactoryPostProcessor datasourceCredentialsVerifier(final Environment environment) {
        verify(environment);
        return beanFactory -> { };
    }

    static void verify(Environment environment) {
        String url = environment.getProperty("spring.datasource.url", "");
        if (url.startsWith(LOCAL_URL_PREFIX)) {
            return;
        }
        require(environment, "spring.datasource.username", "BOFA_DB_USERNAME");
        require(environment, "spring.datasource.password", "BOFA_DB_PASSWORD");
    }

    private static void require(Environment environment, String key, String variable) {
        String value;
        try {
            value = environment.getProperty(key);
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            value = null;
        }
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(key + " is not set; export " + variable);
        }
    }
}
