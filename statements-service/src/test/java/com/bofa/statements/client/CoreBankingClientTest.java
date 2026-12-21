package com.bofa.statements.client;

import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class CoreBankingClientTest {

    @Test(expected = IllegalStateException.class)
    public void startUpFailsWhenPasswordIsMissing() {
        client("").init();
    }

    @Test(expected = IllegalStateException.class)
    public void startUpFailsWhenPasswordIsBlank() {
        client("  ").init();
    }

    @Test
    public void startsWithSuppliedPassword() {
        client("x").init();
    }

    private static CoreBankingClient client(String password) {
        CoreBankingClient client = new CoreBankingClient();
        ReflectionTestUtils.setField(client, "username", "svc.payments");
        ReflectionTestUtils.setField(client, "password", password);
        return client;
    }
}
