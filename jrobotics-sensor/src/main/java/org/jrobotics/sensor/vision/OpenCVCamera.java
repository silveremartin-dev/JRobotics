/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.sensor.vision;

import org.bytedeco.javacv.Frame;

import org.bytedeco.javacv.OpenCVFrameConverter;
import org.bytedeco.javacv.OpenCVFrameGrabber;
import org.bytedeco.opencv.opencv_core.Mat;
import org.jrobotics.sensor.AbstractSensor;
import org.jrobotics.sensor.SensorException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Set;

import static org.bytedeco.opencv.global.opencv_imgcodecs.imwrite;

/**
 * Camera sensor implementation using OpenCV via JavaCV.
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.4.0
 */
public class OpenCVCamera extends AbstractSensor<Mat> implements CameraSensor {

    private static final Logger logger = LoggerFactory.getLogger(OpenCVCamera.class);
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".png", ".jpg", ".jpeg", ".bmp");

    private final int deviceId;
    private final OpenCVFrameGrabber grabber;
    private final OpenCVFrameConverter.ToMat converter = new OpenCVFrameConverter.ToMat();
    private final Object cameraLock = new Object();

    private int width = 640;
    private int height = 480;

    /**
     * Creates a new OpenCV Camera.
     * 
     * @param id       the sensor ID
     * @param deviceId the camera device ID (0 for default webcam)
     */
    public OpenCVCamera(String id, int deviceId) {
        super(id, "Camera-" + deviceId, "frame");
        this.deviceId = deviceId;
        this.grabber = new OpenCVFrameGrabber(deviceId);
        configureGrabber();
    }

    private void configureGrabber() {
        grabber.setImageWidth(width);
        grabber.setImageHeight(height);
        // Default format: BGR
    }

    @Override
    protected void doStart() throws Exception {
        synchronized (cameraLock) {
            logger.info("Starting camera device {}", deviceId);
            grabber.start();
            double fps = grabber.getFrameRate();
            if (Double.isFinite(fps) && fps > 0) {
                setSampleRate(fps);
            }
        }
    }

    @Override
    protected void doStop() throws Exception {
        super.doStop();
        synchronized (cameraLock) {
            logger.info("Stopping camera device {}", deviceId);
            grabber.stop();
        }
    }

    @Override
    protected void doShutdown() throws Exception {
        super.doShutdown();
        synchronized (cameraLock) {
            grabber.release();
            converter.close();
        }
    }

    @Override
    protected Mat doRead(long timeoutMs) throws Exception {
        synchronized (cameraLock) {
            Frame frame = grabber.grab();
            if (frame == null) {
                return null;
            }

            // Convert to Mat
            // Clone is necessary because the converter reuses the Mat wrapper
            Mat mat = converter.convert(frame);
            return mat != null ? mat.clone() : null;
        }
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public void setResolution(int width, int height) {
        this.width = width;
        this.height = height;
        if (isRunning()) {
            logger.warn("Changing resolution while running requires restart");
            try {
                doStop();
                configureGrabber();
                doStart();
            } catch (Exception e) {
                logger.error("Failed to restart camera after resolution change", e);
            }
        } else {
            configureGrabber();
        }
    }

    @Override
    public void snapshot(String filepath) {
        if (filepath == null || filepath.isBlank()) {
            logger.error("Snapshot failed: filepath must not be blank");
            return;
        }
        Path target = Path.of(filepath).toAbsolutePath().normalize();
        String fileName = target.getFileName() != null ? target.getFileName().toString().toLowerCase() : "";
        boolean allowedExt = ALLOWED_EXTENSIONS.stream().anyMatch(fileName::endsWith);
        if (!allowedExt || filepath.contains("..")) {
            logger.error("Snapshot rejected unsafe path or extension: {}", filepath);
            return;
        }
        Mat frame = null;
        try {
            frame = read().orElseThrow(() -> new SensorException(getId(), "Could not grab frame for snapshot"));
            boolean success = imwrite(target.toString(), frame);
            if (!success) {
                throw new SensorException(getId(), "Failed to write image to " + target);
            }
            logger.info("Snapshot saved to {}", target);
        } catch (Exception e) {
            logger.error("Snapshot failed: {}", e.getMessage());
        } finally {
            if (frame != null) {
                frame.release();
                frame.close();
            }
        }
    }

    @Override
    public void doCalibrate() throws SensorException {
        // Calibration logic (chessboard etc.) could go here
        logger.info("Camera calibration not implemented yet");
    }
}
