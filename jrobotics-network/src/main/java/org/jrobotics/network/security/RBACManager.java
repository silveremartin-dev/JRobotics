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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Role-Based Access Control (RBAC) for Robot Dashboard and API.
 *
 * <p>
 * Defines roles and permissions for controlling access to robot
 * operations, telemetry, and configuration.
 * </p>
 *
 * <p>
 * <b>Default Roles:</b>
 * </p>
 * <ul>
 * <li>ADMIN - Full access to all operations</li>
 * <li>OPERATOR - Control and monitor robots</li>
 * <li>VIEWER - Read-only access to telemetry</li>
 * <li>GUEST - Limited public access</li>
 * </ul>
 *
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.6.0
 */
public class RBACManager {

    private final Map<String, Role> roles = new ConcurrentHashMap<>();
    private final Map<String, User> users = new ConcurrentHashMap<>();

    /**
     * Creates a new RBAC manager with default roles.
     */
    public RBACManager() {
        initializeDefaultRoles();
    }

    private void initializeDefaultRoles() {
        // Admin role - full access
        Role admin = new Role("ADMIN", "Administrator with full access");
        admin.addPermission(Permission.ALL);
        roles.put(admin.getName(), admin);

        // Operator role - control and monitor
        Role operator = new Role("OPERATOR", "Can control and monitor robots");
        operator.addPermission(Permission.ROBOT_CONTROL);
        operator.addPermission(Permission.ROBOT_MONITOR);
        operator.addPermission(Permission.TELEMETRY_READ);
        operator.addPermission(Permission.CONFIG_READ);
        roles.put(operator.getName(), operator);

        // Viewer role - read-only
        Role viewer = new Role("VIEWER", "Read-only access");
        viewer.addPermission(Permission.TELEMETRY_READ);
        viewer.addPermission(Permission.STATUS_READ);
        roles.put(viewer.getName(), viewer);

        // Guest role - minimal access
        Role guest = new Role("GUEST", "Limited public access");
        guest.addPermission(Permission.STATUS_READ);
        roles.put(guest.getName(), guest);
    }

    /**
     * Registers a new user.
     *
     * @param username     the username
     * @param passwordHash the password hash (SHA-256)
     * @param roleName     the role to assign
     * @return the created user
     */
    public User registerUser(String username, String passwordHash, String roleName) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username must not be null or blank");
        }
        if (passwordHash == null) {
            throw new IllegalArgumentException("Password hash must not be null");
        }
        if (roleName == null) {
            throw new IllegalArgumentException("Unknown role: null");
        }
        Role role = roles.get(roleName);
        if (role == null) {
            throw new IllegalArgumentException("Unknown role: " + roleName);
        }

        User user = new User(username, passwordHash, role);
        users.put(username, user);
        return user;
    }

    /**
     * Authenticates a user using constant-time hash comparison.
     *
     * @param username     the username
     * @param passwordHash the password hash
     * @return the user if authenticated, null otherwise
     */
    public User authenticate(String username, String passwordHash) {
        if (username == null || passwordHash == null) {
            return null;
        }
        User user = users.get(username);
        byte[] actual = passwordHash.getBytes(StandardCharsets.UTF_8);
        if (user != null && user.getPasswordHash() != null) {
            byte[] expected = user.getPasswordHash().getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expected, actual)) {
                return user;
            }
        } else {
            // Constant-time dummy comparison to reduce user-enumeration timing signal
            MessageDigest.isEqual(actual, actual);
        }
        return null;
    }

    /**
     * Gets a user by username.
     *
     * @param username the username
     * @return the user or null if not found
     */
    public User getUser(String username) {
        return username != null ? users.get(username) : null;
    }

    /**
     * Checks if a user has a specific permission.
     *
     * @param username   the username
     * @param permission the permission to check
     * @return true if user has permission
     */
    public boolean hasPermission(String username, Permission permission) {
        if (username == null || permission == null) {
            return false;
        }
        User user = users.get(username);
        if (user == null)
            return false;
        return user.getRole().hasPermission(permission);
    }

    /**
     * Adds a custom role.
     *
     * @param role the role to add
     */
    public void addRole(Role role) {
        if (role == null || role.getName() == null) {
            throw new IllegalArgumentException("Role and role name must not be null");
        }
        roles.put(role.getName(), role);
    }

    /**
     * Gets all roles.
     *
     * @return collection of roles
     */
    public Collection<Role> getRoles() {
        return Collections.unmodifiableCollection(roles.values());
    }

    /**
     * Gets a role by name.
     *
     * @param name role name
     * @return the role, or null
     */
    public Role getRole(String name) {
        return name != null ? roles.get(name) : null;
    }

    /**
     * Available permissions.
     */
    public enum Permission {
        ALL, // Full access
        ROBOT_CONTROL, // Start, stop, move robots
        ROBOT_MONITOR, // View robot status
        ROBOT_CONFIGURE, // Change robot configuration
        TELEMETRY_READ, // Read sensor data
        TELEMETRY_WRITE, // Inject test data
        STATUS_READ, // Read system status
        CONFIG_READ, // Read configuration
        CONFIG_WRITE, // Modify configuration
        USER_MANAGE, // Manage users
        FIRMWARE_UPDATE // OTA updates
    }

    /**
     * Role definition.
     */
    public static class Role {
        private final String name;
        private final String description;
        private final Set<Permission> permissions = EnumSet.noneOf(Permission.class);

        public Role(String name, String description) {
            this.name = name;
            this.description = description;
        }

        public String getName() {
            return name;
        }

        public String getDescription() {
            return description;
        }

        public void addPermission(Permission permission) {
            permissions.add(permission);
        }

        public void removePermission(Permission permission) {
            permissions.remove(permission);
        }

        public boolean hasPermission(Permission permission) {
            return permissions.contains(Permission.ALL) || permissions.contains(permission);
        }

        public Set<Permission> getPermissions() {
            return Collections.unmodifiableSet(permissions);
        }
    }

    /**
     * User definition.
     */
    public static class User {
        private final String username;
        private final String passwordHash;
        private final Role role;
        private volatile String token;
        private volatile long tokenExpiry;

        public User(String username, String passwordHash, Role role) {
            this.username = username;
            this.passwordHash = passwordHash;
            this.role = role;
        }

        public String getUsername() {
            return username;
        }

        public String getPasswordHash() {
            return passwordHash;
        }

        public Role getRole() {
            return role;
        }

        public synchronized void setToken(String token, long expiryMs) {
            this.token = token;
            this.tokenExpiry = System.currentTimeMillis() + expiryMs;
        }

        public String getToken() {
            return token;
        }

        public boolean isTokenValid() {
            return token != null && System.currentTimeMillis() < tokenExpiry;
        }

        public synchronized void invalidateToken() {
            this.token = null;
            this.tokenExpiry = 0;
        }
    }
}
