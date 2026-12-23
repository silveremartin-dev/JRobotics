/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.network.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Authentication service for robot systems.
 *
 * <p>
 * Provides user authentication, token generation, and session management.
 * </p>
 *
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.6.0
 */
public class AuthenticationService {

    private static final Logger logger = LoggerFactory.getLogger(AuthenticationService.class);
    private static final long DEFAULT_TOKEN_EXPIRY_MS = 3600000; // 1 hour
    private static final String PBKDF2_PREFIX = "pbkdf2$";
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    private final RBACManager rbacManager;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Creates authentication service with RBAC manager.
     *
     * @param rbacManager the RBAC manager
     */
    public AuthenticationService(RBACManager rbacManager) {
        this.rbacManager = rbacManager;
    }

    /**
     * Authenticates a user and generates a session token.
     *
     * @param username the username
     * @param password the plain-text password
     * @return authentication result
     */
    public AuthResult authenticate(String username, String password) {
        if (username == null || password == null) {
            return new AuthResult(false, null, null, "Invalid credentials");
        }
        RBACManager.User user = rbacManager.getUser(username);
        if (user == null || user.getPasswordHash() == null) {
            // Perform dummy KDF work to mitigate user-enumeration timing side-channels
            verifyPassword(password, hashPassword("dummy-constant-time-pad"));
            logger.warn("Authentication failed for user: {}", username);
            return new AuthResult(false, null, null, "Invalid credentials");
        }

        if (!verifyPassword(password, user.getPasswordHash())) {
            logger.warn("Authentication failed for user: {}", username);
            return new AuthResult(false, null, null, "Invalid credentials");
        }

        // Generate token
        String token = generateToken();
        user.setToken(token, DEFAULT_TOKEN_EXPIRY_MS);

        logger.info("User authenticated: {}", username);
        return new AuthResult(true, token, user.getRole().getName(), null);
    }

    /**
     * Validates a session token.
     *
     * @param username the username
     * @param token    the token to validate
     * @return true if token is valid
     */
    public boolean validateToken(String username, String token) {
        if (username == null || token == null) {
            return false;
        }
        RBACManager.User user = rbacManager.getUser(username);
        if (user == null || !user.isTokenValid()) {
            return false;
        }
        String storedToken = user.getToken();
        if (storedToken == null) {
            return false;
        }

        byte[] expected = storedToken.getBytes(StandardCharsets.UTF_8);
        byte[] actual = token.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    /**
     * Invalidates a user's session.
     *
     * @param username the username
     */
    public void logout(String username) {
        if (username != null) {
            RBACManager.User user = rbacManager.getUser(username);
            if (user != null) {
                user.invalidateToken();
            }
        }
        logger.info("User logged out: {}", username);
    }

    /**
     * Registers a new user.
     *
     * @param username the username
     * @param password the plain-text password
     * @param roleName the role to assign
     * @return the registered user
     */
    public RBACManager.User registerUser(String username, String password, String roleName) {
        String passwordHash = hashPassword(password);
        return rbacManager.registerUser(username, passwordHash, roleName);
    }

    /**
     * Checks if a user has a specific permission.
     *
     * @param username   the username
     * @param permission the permission to check
     * @return true if authorized
     */
    public boolean isAuthorized(String username, RBACManager.Permission permission) {
        return rbacManager.hasPermission(username, permission);
    }

    /**
     * Hashes a password using salted PBKDF2WithHmacSHA256.
     *
     * @param password the plain-text password
     * @return the salted encoded hash
     */
    public String hashPassword(String password) {
        if (password == null) {
            throw new IllegalArgumentException("Password must not be null");
        }
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        byte[] derived = pbkdf2(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS);
        return PBKDF2_PREFIX
                + Base64.getEncoder().encodeToString(salt)
                + "$"
                + Base64.getEncoder().encodeToString(derived);
    }

    /**
     * Verifies a plain-text password against a stored salted PBKDF2 hash in constant time.
     *
     * @param password   the plain-text password
     * @param storedHash the stored hash
     * @return true if the password matches
     */
    public boolean verifyPassword(String password, String storedHash) {
        if (password == null || storedHash == null) {
            return false;
        }
        if (storedHash.startsWith(PBKDF2_PREFIX)) {
            String[] parts = storedHash.substring(PBKDF2_PREFIX.length()).split("\\$");
            if (parts.length != 2) {
                return false;
            }
            try {
                byte[] salt = Base64.getDecoder().decode(parts[0]);
                byte[] expected = Base64.getDecoder().decode(parts[1]);
                byte[] actual = pbkdf2(password.toCharArray(), salt, PBKDF2_ITERATIONS, expected.length * 8);
                return MessageDigest.isEqual(expected, actual);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        // Fallback for legacy pre-hashed credentials
        byte[] expected = storedHash.getBytes(StandardCharsets.UTF_8);
        byte[] actual = password.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    private byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
            try {
                SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                return skf.generateSecret(spec).getEncoded();
            } finally {
                spec.clearPassword();
            }
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 not available", e);
        }
    }

    private String generateToken() {
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
    }

    /**
     * Authentication result.
     */
    public static class AuthResult {
        private final boolean success;
        private final String token;
        private final String role;
        private final String error;

        public AuthResult(boolean success, String token, String role, String error) {
            this.success = success;
            this.token = token;
            this.role = role;
            this.error = error;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getToken() {
            return token;
        }

        public String getRole() {
            return role;
        }

        public String getError() {
            return error;
        }
    }
}
