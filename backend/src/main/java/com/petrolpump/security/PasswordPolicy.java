package com.petrolpump.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Password rules, following current NIST guidance (SP 800-63B): length matters most, known-weak
 * passwords are rejected, and there are no arbitrary composition rules ("one symbol, one digit"),
 * which push users toward predictable patterns such as {@code Password1!}.
 *
 * <ul>
 *   <li>12 to 128 characters (counted as Unicode code points - passphrases welcome);</li>
 *   <li>not a common password, ignoring case;</li>
 *   <li>not containing the username or the e-mail's local part;</li>
 *   <li>not a single repeated character.</li>
 * </ul>
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;
    /** Username / e-mail fragments shorter than this are too generic to forbid ("ab" in many words). */
    static final int MIN_IDENTITY_FRAGMENT = 3;

    private static final String COMMON_PASSWORDS = "security/common-passwords.txt";

    private final Set<String> commonPasswords;

    public PasswordPolicy() {
        this(loadCommonPasswords());
    }

    PasswordPolicy(Set<String> commonPasswords) {
        this.commonPasswords = Set.copyOf(commonPasswords);
    }

    /**
     * @return violation messages, empty if the password is acceptable; messages complete the
     *         sentence "password ...", like validation messages elsewhere
     */
    public List<String> check(String password, String username, String email) {
        List<String> violations = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            violations.add("must not be empty");
            return violations;
        }
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            violations.add("must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (commonPasswords.contains(lower)) {
            violations.add("is too common; choose a less predictable password");
        }
        if (containsIdentity(lower, username) || containsIdentity(lower, emailLocalPart(email))) {
            violations.add("must not contain your username or e-mail address");
        }
        if (password.codePoints().distinct().count() == 1) {
            violations.add("must not be a single repeated character");
        }
        return violations;
    }

    private static boolean containsIdentity(String lowerPassword, String identity) {
        if (identity == null) {
            return false;
        }
        String normalized = identity.strip().toLowerCase(Locale.ROOT);
        return normalized.length() >= MIN_IDENTITY_FRAGMENT && lowerPassword.contains(normalized);
    }

    private static String emailLocalPart(String email) {
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }

    private static Set<String> loadCommonPasswords() {
        InputStream in = PasswordPolicy.class.getClassLoader().getResourceAsStream(COMMON_PASSWORDS);
        if (in == null) {
            throw new IllegalStateException(COMMON_PASSWORDS + " is missing from the classpath");
        }
        Set<String> passwords = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String entry = line.strip();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    passwords.add(entry.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + COMMON_PASSWORDS, e);
        }
        return passwords;
    }
}
