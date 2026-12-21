package com.bofa.corebanking;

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

import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class PasswordHashingTest {

    private static final String LEGACY_A = "legacy.md5user.a";
    private static final String LEGACY_B = "legacy.md5user.b";
    private static final String PASSWORD = "Legacy#Pass1";
    private static final String MD5_OF_PASSWORD = "f68ea141a12a643f9456d950ea6e5ea3";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Before
    public void legacyUsers() {
        for (String user : new String[]{LEGACY_A, LEGACY_B}) {
            jdbc.update("DELETE FROM app_user WHERE username = ?", user);
            jdbc.update("INSERT INTO app_user (username, password_hash, role, cif, enabled) VALUES (?, ?, 'CUSTOMER', '100000001', TRUE)",
                    user, MD5_OF_PASSWORD);
        }
    }

    @Test
    public void seededUsersHaveSaltedBcryptHashes() {
        List<String> hashes = jdbc.queryForList(
                "SELECT password_hash FROM app_user WHERE username NOT LIKE 'legacy.%'", String.class);
        for (String hash : hashes) {
            assertTrue(hash, hash.startsWith("{bcrypt}$2a$"));
        }
        assertEquals("users sharing a password must not share a hash", hashes.size(), new HashSet<String>(hashes).size());
        assertNotEquals(storedHash("dana.whitfield"), storedHash("marcus.oyelaran"));
    }

    @Test
    public void seededUsersStillLogIn() {
        assertEquals(HttpStatus.OK, login("dana.whitfield", "Welcome1!"));
        assertEquals(HttpStatus.OK, login("marcus.oyelaran", "Welcome1!"));
        assertEquals(HttpStatus.UNAUTHORIZED, login("dana.whitfield", "wrong"));
    }

    @Test
    public void legacyMd5UserLogsInOnceAndTheRowIsUpgradedToBcrypt() {
        assertEquals(HttpStatus.OK, login(LEGACY_A, PASSWORD));

        String stored = storedHash(LEGACY_A);
        assertTrue(stored, stored.startsWith("{bcrypt}$2a$"));
        assertEquals("upgraded user can still log in", HttpStatus.OK, login(LEGACY_A, PASSWORD));
        assertEquals(stored, storedHash(LEGACY_A));
        assertEquals(HttpStatus.UNAUTHORIZED, login(LEGACY_A, "wrong"));
    }

    @Test
    public void samePasswordForTwoUsersGivesDifferentHashes() {
        assertEquals(HttpStatus.OK, login(LEGACY_A, PASSWORD));
        assertEquals(HttpStatus.OK, login(LEGACY_B, PASSWORD));
        assertNotEquals(storedHash(LEGACY_A), storedHash(LEGACY_B));
    }

    @Test
    public void wrongPasswordIsRefusedAndLeavesTheLegacyHashAlone() {
        assertEquals(HttpStatus.UNAUTHORIZED, login(LEGACY_A, "wrong"));
        assertEquals(MD5_OF_PASSWORD, storedHash(LEGACY_A));
    }

    @Test
    public void storedHashIsNotAcceptedAsThePassword() {
        assertEquals(HttpStatus.UNAUTHORIZED, login(LEGACY_A, MD5_OF_PASSWORD));
        assertEquals(HttpStatus.UNAUTHORIZED, login("dana.whitfield", storedHash("dana.whitfield")));
    }

    private HttpStatus login(String user, String password) {
        return rest.withBasicAuth(user, password).getForEntity("/api/v1/customers/me", String.class).getStatusCode();
    }

    private String storedHash(String user) {
        return jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = ?", String.class, user);
    }
}
