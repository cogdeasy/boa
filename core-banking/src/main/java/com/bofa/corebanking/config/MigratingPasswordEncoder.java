package com.bofa.corebanking.config;

import com.bofa.common.crypto.LegacyTokenCipher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/**
 * Stores passwords as salted BCrypt in the {@code {bcrypt}$2a$...} format read by Spring Security 5's
 * DelegatingPasswordEncoder (not available on Spring Security 4.2). Still verifies the unsalted MD5 hashes
 * migrated from the 2009 IAM store so those users can be re-hashed on their next successful login.
 */
public class MigratingPasswordEncoder implements PasswordEncoder {

    private static final String BCRYPT_PREFIX = "{bcrypt}";
    private static final Pattern LEGACY_MD5 = Pattern.compile("[0-9a-f]{32}");

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final String timingPad = bcrypt.encode("timing-pad");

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
        if (isLegacy(encoded)) {
            boolean ok = MessageDigest.isEqual(
                    LegacyTokenCipher.hashPassword(raw.toString()).getBytes(StandardCharsets.US_ASCII),
                    encoded.getBytes(StandardCharsets.US_ASCII));
            if (!ok) {
                // A failed legacy check costs the same as a failed BCrypt check, so timing does not reveal legacy accounts.
                bcrypt.matches(raw, timingPad);
            }
            return ok;
        }
        return false;
    }

    /** True for a stored hash that must be replaced with BCrypt. */
    public boolean isLegacy(String encoded) {
        return encoded != null && LEGACY_MD5.matcher(encoded).matches();
    }
}
