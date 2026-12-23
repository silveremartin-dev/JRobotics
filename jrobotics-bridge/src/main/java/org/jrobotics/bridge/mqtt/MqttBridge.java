/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.bridge.mqtt;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.jrobotics.core.AbstractComponent;
import org.jrobotics.core.ComponentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Bridge for MQTT connectivity.
 * 
 * <p>
 * Allows the robot to publish telemetry and receive commands via an MQTT
 * broker.
 * </p>
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.5.0
 */
public class MqttBridge extends AbstractComponent implements MqttCallback {

    private static final Logger logger = LoggerFactory.getLogger(MqttBridge.class);
    private static final Pattern SAFE_TOPIC_SEGMENT = Pattern.compile("^[a-zA-Z0-9/_-]+$");
    private static final int CONNECT_TIMEOUT_SECONDS = 15;

    private final String brokerUrl;
    private final String clientId;
    private MqttClient client;

    private final String baseTopic;

    public MqttBridge(String id, String brokerUrl, String clientId) {
        super(id, "MQTT-Bridge-" + clientId, ComponentType.COMMUNICATION);
        if (brokerUrl == null || brokerUrl.isBlank()) {
            throw new IllegalArgumentException("Broker URL must not be blank");
        }
        if (clientId == null || !SAFE_TOPIC_SEGMENT.matcher(clientId).matches() || clientId.contains("/")) {
            throw new IllegalArgumentException("Invalid MQTT clientId: " + clientId);
        }
        this.brokerUrl = brokerUrl;
        this.clientId = clientId;
        this.baseTopic = "jrobotics/" + clientId;
    }

    @Override
    protected void doStart() throws Exception {
        logger.info("Connecting to MQTT broker: {}", brokerUrl);
        client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
        client.setCallback(this);

        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(CONNECT_TIMEOUT_SECONDS);

        client.connect(options);
        logger.info("Connected to MQTT broker");

        // Subscribe to commands
        String commandTopic = baseTopic + "/command";
        client.subscribe(commandTopic);
        logger.info("Subscribed to {}", commandTopic);
    }

    @Override
    protected void doStop() throws Exception {
        if (client != null) {
            if (client.isConnected()) {
                try {
                    client.disconnect();
                } catch (Exception ignored) {
                }
            }
            try {
                client.close(true);
            } catch (Exception ignored) {
            }
            logger.info("Disconnected from MQTT broker");
        }
    }

    /**
     * Publishes a message to a subtopic.
     * 
     * @param subtopic the subtopic (e.g., "telemetry")
     * @param payload  the message payload
     */
    public void publish(String subtopic, String payload) {
        if (!isRunning() || client == null || !client.isConnected()) {
            return;
        }
        if (subtopic == null || !SAFE_TOPIC_SEGMENT.matcher(subtopic).matches() || payload == null) {
            logger.warn("Rejected invalid MQTT subtopic or null payload: {}", subtopic);
            return;
        }

        String topic = baseTopic + "/" + subtopic;
        try {
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(0);
            client.publish(topic, message);
        } catch (MqttException e) {
            logger.error("Failed to publish to {}: {}", topic, e.getMessage());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        logger.warn("MQTT connection lost: {}", cause != null ? cause.getMessage() : "unknown reason");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) throws Exception {
        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
        logger.debug("MQTT Message [{}]: {}", topic, payload);
        // Dispatch command logic here (e.g. via EventBus)
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // QoS 1/2 confirmation
    }
}
