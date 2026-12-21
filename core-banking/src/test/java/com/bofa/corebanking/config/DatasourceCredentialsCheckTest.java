package com.bofa.corebanking.config;

import org.junit.Test;
import org.springframework.mock.env.MockEnvironment;

public class DatasourceCredentialsCheckTest {

    private static final String ORACLE_URL = "jdbc:oracle:thin:@db.example.test:1521/BOACORE";

    @Test
    public void localInMemoryDatabaseNeedsNoCredentials() {
        DatasourceCredentialsCheck.verify(new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:h2:mem:corebank;MODE=Oracle")
                .withProperty("spring.datasource.password", ""));
    }

    @Test(expected = IllegalStateException.class)
    public void startUpFailsWhenPasswordVariableIsMissing() {
        DatasourceCredentialsCheck.verify(new MockEnvironment()
                .withProperty("spring.datasource.url", ORACLE_URL)
                .withProperty("spring.datasource.username", "app")
                .withProperty("spring.datasource.password", "${BOFA_DB_PASSWORD}"));
    }

    @Test(expected = IllegalStateException.class)
    public void startUpFailsWhenPasswordIsBlank() {
        DatasourceCredentialsCheck.verify(new MockEnvironment()
                .withProperty("spring.datasource.url", ORACLE_URL)
                .withProperty("spring.datasource.username", "app")
                .withProperty("spring.datasource.password", " "));
    }

    @Test(expected = IllegalStateException.class)
    public void startUpFailsWhenUsernameVariableIsMissing() {
        DatasourceCredentialsCheck.verify(new MockEnvironment()
                .withProperty("spring.datasource.url", ORACLE_URL)
                .withProperty("spring.datasource.username", "${BOFA_DB_USERNAME}")
                .withProperty("spring.datasource.password", "x"));
    }

    @Test
    public void suppliedCredentialsPass() {
        DatasourceCredentialsCheck.verify(new MockEnvironment()
                .withProperty("spring.datasource.url", ORACLE_URL)
                .withProperty("spring.datasource.username", "app")
                .withProperty("spring.datasource.password", "x"));
    }
}
