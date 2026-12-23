/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.network.ota;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Over-The-Air (OTA) Update Manager for robot firmware.
 *
 * <p>
 * Manages firmware updates including version checking, downloading,
 * verification, and installation coordination.
 * </p>
 *
 * <p>
 * <b>Features:</b>
 * </p>
 * <ul>
 * <li>Version comparison and update detection</li>
 * <li>Secure download with checksum verification</li>
 * <li>Atomic update installation</li>
 * <li>Rollback support</li>
 * </ul>
 *
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.6.0
 */
public class OTAUpdateManager {

    private static final Logger logger = LoggerFactory.getLogger(OTAUpdateManager.class);
    private static final int MAX_METADATA_BYTES = 1024 * 1024; // 1 MB
    private static final long MAX_FIRMWARE_BYTES = 100L * 1024 * 1024; // 100 MB
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    private final String currentVersion;
    private final String updateServerUrl;
    private final Path firmwareDirectory;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "OTA-Update-Worker");
        t.setDaemon(true);
        return t;
    });

    private volatile UpdateStatus status = UpdateStatus.IDLE;
    private volatile double downloadProgress = 0;
    private UpdateListener listener;

    /**
     * Creates an OTA update manager.
     *
     * @param currentVersion    current firmware version
     * @param updateServerUrl   URL of the update server
     * @param firmwareDirectory local directory for firmware files
     */
    public OTAUpdateManager(String currentVersion, String updateServerUrl, Path firmwareDirectory) {
        this.currentVersion = currentVersion;
        this.updateServerUrl = updateServerUrl;
        this.firmwareDirectory = firmwareDirectory;
    }

    /**
     * Sets the update listener.
     *
     * @param listener callback for update events
     */
    public void setUpdateListener(UpdateListener listener) {
        this.listener = listener;
    }

    /**
     * Checks for available updates.
     *
     * @return update info if available, null otherwise
     */
    public CompletableFuture<UpdateInfo> checkForUpdates() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                status = UpdateStatus.CHECKING;
                notifyListener("Checking for updates...");

                URI uri = URI.create(updateServerUrl + "/version.json");
                validateUpdateUri(uri);
                URL url = uri.toURL();
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);

                int responseCode = conn.getResponseCode();
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    status = UpdateStatus.IDLE;
                    return null;
                }

                try (InputStream in = conn.getInputStream()) {
                    byte[] payload = in.readNBytes(MAX_METADATA_BYTES + 1);
                    if (payload.length > MAX_METADATA_BYTES) {
                        throw new IOException("Update metadata exceeds maximum allowed size");
                    }
                    JsonNode root = mapper.readTree(payload);
                    String version = root.path("version").asText(null);
                    String downloadUrl = root.path("downloadUrl").asText(null);
                    String checksum = root.path("checksum").asText(null);
                    String releaseNotes = root.path("releaseNotes").asText(null);

                    if (version != null && isNewerVersion(version, currentVersion)) {
                        UpdateInfo info = new UpdateInfo(version, downloadUrl, checksum, releaseNotes);
                        status = UpdateStatus.UPDATE_AVAILABLE;
                        notifyListener("Update available: " + version);
                        return info;
                    }
                }

                status = UpdateStatus.IDLE;
                notifyListener("No updates available");
                return null;

            } catch (IOException e) {
                logger.error("Failed to check for updates", e);
                status = UpdateStatus.ERROR;
                return null;
            }
        }, executor);
    }

    /**
     * Downloads and installs an update.
     *
     * @param updateInfo the update to install
     * @return future that completes when installation is done
     */
    public CompletableFuture<Boolean> downloadAndInstall(UpdateInfo updateInfo) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // Download
                status = UpdateStatus.DOWNLOADING;
                notifyListener("Downloading update " + updateInfo.getVersion());

                String safeVersion = updateInfo.getVersion().replaceAll("[^a-zA-Z0-9._-]", "");
                if (safeVersion.isEmpty() || safeVersion.contains("..")) {
                    logger.error("Invalid or malicious version string: {}", updateInfo.getVersion());
                    status = UpdateStatus.ERROR;
                    return false;
                }

                Path downloadPath = firmwareDirectory.resolve("update-" + safeVersion + ".bin").normalize();
                if (!downloadPath.startsWith(firmwareDirectory.normalize())) {
                    logger.error("Path traversal detected for version: {}", updateInfo.getVersion());
                    status = UpdateStatus.ERROR;
                    return false;
                }

                boolean downloaded = downloadFile(updateInfo.getDownloadUrl(), downloadPath);

                if (!downloaded) {
                    status = UpdateStatus.ERROR;
                    return false;
                }

                // Verify checksum
                status = UpdateStatus.VERIFYING;
                notifyListener("Verifying download...");

                if (!verifyChecksum(downloadPath, updateInfo.getChecksum())) {
                    logger.error("Checksum verification failed");
                    Files.deleteIfExists(downloadPath);
                    status = UpdateStatus.ERROR;
                    return false;
                }

                // Install
                status = UpdateStatus.INSTALLING;
                notifyListener("Installing update...");

                // Backup current firmware
                Path currentFirmware = firmwareDirectory.resolve("current.bin");
                Path backupFirmware = firmwareDirectory.resolve("backup.bin");
                if (Files.exists(currentFirmware)) {
                    Files.copy(currentFirmware, backupFirmware, StandardCopyOption.REPLACE_EXISTING);
                }

                // Install new firmware
                Files.move(downloadPath, currentFirmware, StandardCopyOption.REPLACE_EXISTING);

                status = UpdateStatus.COMPLETE;
                notifyListener("Update installed: " + updateInfo.getVersion());
                return true;

            } catch (IOException e) {
                logger.error("Update installation failed", e);
                status = UpdateStatus.ERROR;
                return false;
            }
        }, executor);
    }

    /**
     * Rolls back to the previous firmware version.
     *
     * @return true if rollback successful
     */
    public boolean rollback() {
        try {
            Path currentFirmware = firmwareDirectory.resolve("current.bin");
            Path backupFirmware = firmwareDirectory.resolve("backup.bin");

            if (!Files.exists(backupFirmware)) {
                logger.warn("No backup firmware available for rollback");
                return false;
            }

            Files.move(backupFirmware, currentFirmware, StandardCopyOption.REPLACE_EXISTING);
            logger.info("Rollback completed");
            return true;

        } catch (IOException e) {
            logger.error("Rollback failed", e);
            return false;
        }
    }

    private void validateUpdateUri(URI uri) throws IOException {
        if (uri == null || uri.getScheme() == null || uri.getHost() == null) {
            throw new IOException("Invalid update URI: " + uri);
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        URI baseUri = URI.create(updateServerUrl);
        if (!"https".equals(scheme)) {
            boolean isLocalDev = "http".equals(scheme)
                    && ("localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost()));
            if (!isLocalDev) {
                throw new IOException("Insecure OTA protocol rejected (HTTPS required): " + uri);
            }
        }
        if (baseUri.getHost() != null && !baseUri.getHost().equalsIgnoreCase(uri.getHost())) {
            throw new IOException("OTA download host mismatch (SSRF blocked): " + uri.getHost());
        }
    }

    private boolean downloadFile(String urlStr, Path destination) throws IOException {
        if (urlStr == null || urlStr.isBlank()) {
            throw new IOException("Download URL must not be empty");
        }
        URI uri = URI.create(urlStr);
        validateUpdateUri(uri);
        URL url = uri.toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);

        int responseCode = conn.getResponseCode();
        if (responseCode != HttpURLConnection.HTTP_OK) {
            throw new IOException("Download failed with HTTP status " + responseCode);
        }

        long contentLength = conn.getContentLengthLong();
        if (contentLength > MAX_FIRMWARE_BYTES) {
            throw new IOException("Firmware image exceeds maximum allowed size: " + contentLength);
        }

        try (InputStream in = conn.getInputStream();
                OutputStream out = Files.newOutputStream(destination)) {

            byte[] buffer = new byte[8192];
            int bytesRead;
            long totalRead = 0;

            while ((bytesRead = in.read(buffer)) != -1) {
                totalRead += bytesRead;
                if (totalRead > MAX_FIRMWARE_BYTES) {
                    throw new IOException("Firmware download exceeded maximum size limit");
                }
                out.write(buffer, 0, bytesRead);

                if (contentLength > 0) {
                    downloadProgress = (double) totalRead / contentLength;
                }
            }
        }

        downloadProgress = 1.0;
        return true;
    }

    private boolean verifyChecksum(Path file, String expectedChecksum) {
        if (expectedChecksum == null) {
            return false;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, bytesRead);
                }
            }
            byte[] hash = digest.digest();

            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1)
                    hexString.append('0');
                hexString.append(hex);
            }

            byte[] actualBytes = hexString.toString().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            byte[] expectedBytes = expectedChecksum.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(actualBytes, expectedBytes);

        } catch (NoSuchAlgorithmException | IOException e) {
            logger.error("Checksum verification error", e);
            return false;
        }
    }

    /**
     * Shuts down the OTA update executor service.
     */
    public void shutdown() {
        executor.shutdownNow();
    }

    private boolean isNewerVersion(String remote, String local) {
        // Simple semantic version comparison
        String[] remoteParts = remote.split("\\.");
        String[] localParts = local.split("\\.");

        for (int i = 0; i < Math.min(remoteParts.length, localParts.length); i++) {
            try {
                int r = Integer.parseInt(remoteParts[i]);
                int l = Integer.parseInt(localParts[i]);
                if (r > l)
                    return true;
                if (r < l)
                    return false;
            } catch (NumberFormatException e) {
                // Fall back to string comparison
                int cmp = remoteParts[i].compareTo(localParts[i]);
                if (cmp != 0)
                    return cmp > 0;
            }
        }

        return remoteParts.length > localParts.length;
    }

    private void notifyListener(String message) {
        if (listener != null) {
            listener.onStatusChange(status, message);
        }
    }

    public UpdateStatus getStatus() {
        return status;
    }

    public double getDownloadProgress() {
        return downloadProgress;
    }

    public String getCurrentVersion() {
        return currentVersion;
    }

    /**
     * Update status enumeration.
     */
    public enum UpdateStatus {
        IDLE, CHECKING, UPDATE_AVAILABLE, DOWNLOADING, VERIFYING, INSTALLING, COMPLETE, ERROR
    }

    /**
     * Update information.
     */
    public static class UpdateInfo {
        private final String version;
        private final String downloadUrl;
        private final String checksum;
        private final String releaseNotes;

        public UpdateInfo(String version, String downloadUrl, String checksum, String releaseNotes) {
            this.version = version;
            this.downloadUrl = downloadUrl;
            this.checksum = checksum;
            this.releaseNotes = releaseNotes;
        }

        public String getVersion() {
            return version;
        }

        public String getDownloadUrl() {
            return downloadUrl;
        }

        public String getChecksum() {
            return checksum;
        }

        public String getReleaseNotes() {
            return releaseNotes;
        }
    }

    /**
     * Listener for update events.
     */
    public interface UpdateListener {
        void onStatusChange(UpdateStatus status, String message);
    }
}
