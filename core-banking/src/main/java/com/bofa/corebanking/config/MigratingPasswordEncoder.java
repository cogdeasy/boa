package com.bofa.corebanking.config;

import com.bofa.common.crypto.LegacyTokenCipher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/**
 * Stores passwords as BCrypt in the DelegatingPasswordEncoder format ({@code {bcrypt}$2a$...}) and still
 * verifies the unsalted MD5 hashes migrated from the 2009 IAM store so those users can be re-hashed on login.
 * Spring Security 4.2 (Boot 1.5) has no DelegatingPasswordEncoder; the stored format is the one it reads.
 */
public class MigratingPasswordEncoder implements PasswordEncoder {

    static final String BCRYPT_PREFIX = "{bcrypt}";
    private static final Pattern LEGACY_MD5 = Pattern.compile("[0-9a-f]{32}");

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    @Override
    public String encode(CharSequence raw) {
        return BCRYPT_PREFIX + bcrypt.encode(raw);
    }

    @Override
    public boolean matches(CharSequence raw, String encoded) {
        if (raw == null || encoded == null) {
            return false;
        }
        if (encoded.startsWith(BCRYPT_PREFIX)) {
            return bcrypt.matches(raw, encoded.substring(BCRYPT_PREFIX.length()));
        }
        if (LEGACY_MD5.matcher(encoded).matches()) {
            return MessageDigest.isEqual(
                    LegacyTokenCipher.hashPassword(raw.toString()).getBytes(StandardCharsets.US_ASCII),
                    encoded.getBytes(StandardCharsets.US_ASCII));
        }
        return false;
    }

    public boolean needsUpgrade(String encoded) {
        return encoded == null || !encoded.startsWith(BCRYPT_PREFIX);
    }
}
