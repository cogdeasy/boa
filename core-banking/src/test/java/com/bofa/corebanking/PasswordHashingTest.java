package com.bofa.corebanking;

import com.bofa.corebanking.config.MigratingPasswordEncoder;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class PasswordHashingTest {

    private static final String USER = "legacy.md5user";
    private static final String PASSWORD = "Legacy#Pass1";
    private static final String MD5_OF_PASSWORD = "f68ea141a12a643f9456d950ea6e5ea3";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    private final MigratingPasswordEncoder encoder = new MigratingPasswordEncoder();

    @Before
    public void legacyUser() {
        jdbc.update("DELETE FROM app_user WHERE username = ?", USER);
        jdbc.update("INSERT INTO app_user (username, password_hash, role, cif, enabled) VALUES (?, ?, 'CUSTOMER', '100000001', TRUE)",
                USER, MD5_OF_PASSWORD);
    }

    @Test
    public void newPasswordsAreStoredAsSaltedBcrypt() {
        String first = encoder.encode(PASSWORD);
        String second = encoder.encode(PASSWORD);
        assertTrue(first, first.startsWith("{bcrypt}$2a$"));
        assertNotEquals("same password must not give the same hash", first, second);
        assertTrue(encoder.matches(PASSWORD, first));
        assertFalse(encoder.matches("wrong", first));
    }

    @Test
    public void legacyMd5UserLogsInAndIsRehashedToBcrypt() {
        assertEquals(HttpStatus.OK, login(PASSWORD));

        String stored = storedHash();
        assertTrue(stored, stored.startsWith("{bcrypt}$2a$"));
        assertTrue(encoder.matches(PASSWORD, stored));
        assertEquals("re-hashed user can still log in", HttpStatus.OK, login(PASSWORD));
        assertEquals(HttpStatus.UNAUTHORIZED, login("wrong"));
    }

    @Test
    public void wrongPasswordIsRefusedAndLeavesTheHashAlone() {
        assertEquals(HttpStatus.UNAUTHORIZED, login("wrong"));
        assertEquals(MD5_OF_PASSWORD, storedHash());
    }

    @Test
    public void md5HashIsNotAcceptedAsThePassword() {
        assertEquals(HttpStatus.UNAUTHORIZED, login(MD5_OF_PASSWORD));
    }

    private HttpStatus login(String password) {
        return rest.withBasicAuth(USER, password).getForEntity("/api/v1/customers/me", String.class).getStatusCode();
    }

    private String storedHash() {
        return jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = ?", String.class, USER);
    }
}
