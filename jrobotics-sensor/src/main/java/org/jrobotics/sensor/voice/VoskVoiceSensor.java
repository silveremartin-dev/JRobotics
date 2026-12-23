/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.sensor.voice;

import org.jrobotics.core.concurrent.RobotExecutors;
import org.jrobotics.sensor.AbstractSensor;
import org.jrobotics.sensor.SensorException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vosk.Model;
import org.vosk.Recognizer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Voice sensor implementation using Vosk offline recognition.
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.4.0
 */
public class VoskVoiceSensor extends AbstractSensor<String> implements VoiceSensor {

    private static final Logger logger = LoggerFactory.getLogger(VoskVoiceSensor.class);

    private final String modelPath;
    private volatile Model model;
    private volatile Recognizer recognizer;
    private volatile TargetDataLine microphone;
    private volatile Future<?> captureFuture;

    private volatile boolean capturing = false;

    /**
     * Creates a new Vosk Voice Sensor.
     * 
     * @param id        the sensor ID
     * @param modelPath path to the Vosk model directory
     */
    public VoskVoiceSensor(String id, String modelPath) {
        super(id, "Voice-" + id, "text");
        if (modelPath == null || modelPath.isBlank()) {
            throw new IllegalArgumentException("Model path must not be null or blank");
        }
        this.modelPath = modelPath;
    }

    @Override
    protected void doStart() throws Exception {
        Path resolvedModelPath = Path.of(modelPath).toAbsolutePath().normalize();
        if (!Files.isDirectory(resolvedModelPath)) {
            throw new SensorException(getId(), "Vosk model directory does not exist: " + resolvedModelPath);
        }
        logger.info("Initializing Vosk model from: {}", resolvedModelPath);

        try {
            this.model = new Model(resolvedModelPath.toString());
            this.recognizer = new Recognizer(model, 16000); // 16kHz

            // Setup microphone
            AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);

            if (!AudioSystem.isLineSupported(info)) {
                throw new SensorException(getId(), "Microphone not supported");
            }

            microphone = (TargetDataLine) AudioSystem.getLine(info);
            microphone.open(format);
            microphone.start();

            capturing = true;
            captureFuture = RobotExecutors.backgroundPool().submit(this::captureLoop);
        } catch (Exception e) {
            cleanupNativeResources();
            if (e instanceof SensorException se) {
                throw se;
            }
            throw new SensorException(getId(), "Failed to start VoskVoiceSensor: " + e.getMessage(), e);
        }
    }

    private volatile org.jrobotics.sensor.SensorDataListener<String> localListener;

    @Override
    public void startStreaming(org.jrobotics.sensor.SensorDataListener<String> listener) {
        this.localListener = listener;
        super.startStreaming(listener);
    }

    @Override
    public void stopStreaming() {
        this.localListener = null;
        super.stopStreaming();
    }

    private void captureLoop() {
        byte[] buffer = new byte[4096];
        logger.info("Voice capture started");

        while (capturing && !Thread.currentThread().isInterrupted()) {
            TargetDataLine mic = this.microphone;
            Recognizer rec = this.recognizer;
            if (mic == null || !mic.isOpen() || rec == null) {
                break;
            }
            int nbytes = mic.read(buffer, 0, buffer.length);
            if (nbytes > 0 && capturing) {
                if (rec.acceptWaveForm(buffer, nbytes)) {
                    String result = rec.getResult();
                    String text = parseText(result);
                    if (!text.isEmpty()) {
                        logger.debug("Recognized: {}", text);
                        org.jrobotics.sensor.SensorDataListener<String> listener = this.localListener;
                        if (listener != null) {
                            try {
                                listener.onData(getId(), text, System.nanoTime());
                            } catch (Exception e) {
                                logger.error("Voice listener error", e);
                            }
                        }
                    }
                }
            }
        }
    }

    private static final java.util.regex.Pattern TEXT_PATTERN = 
            java.util.regex.Pattern.compile("\"text\"\\s*:\\s*\"([^\"]*)\"");

    // Robust JSON parsing for Vosk result
    private String parseText(String json) {
        if (json == null) return "";
        java.util.regex.Matcher matcher = TEXT_PATTERN.matcher(json);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return "";
    }

    /**
     * In this implementation, read() returns the last recognized partial result or
     * final result.
     * But since recognition is push-based (audio stream), pulling is tricky.
     * We'll implement read() to peek current final result if available.
     */
    @Override
    protected String doRead(long timeoutMs) throws Exception {
        // For polling usage, this might need redesign.
        // Usually voice is event-driven.
        // We will return the last recognized complete phrase from the recognizer if
        // any.
        // For now, returning null as streaming is preferred.
        return null;
    }

    @Override
    protected void doStop() throws Exception {
        super.doStop();
        this.localListener = null;
        capturing = false;
        if (microphone != null) {
            microphone.stop();
            microphone.close();
            microphone = null;
        }
        Future<?> future = this.captureFuture;
        if (future != null) {
            future.cancel(true);
            try {
                future.get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
            this.captureFuture = null;
        }
        cleanupNativeResources();
    }

    private void cleanupNativeResources() {
        if (microphone != null) {
            try {
                microphone.stop();
                microphone.close();
            } catch (Exception ignored) {
            }
            microphone = null;
        }
        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public String getModelPath() {
        return modelPath;
    }

    @Override
    public boolean isReady() {
        return model != null && recognizer != null;
    }
}
