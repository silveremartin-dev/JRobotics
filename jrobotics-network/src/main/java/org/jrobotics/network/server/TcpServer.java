/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.network.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jrobotics.core.LifecycleException;
import org.jrobotics.network.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * TCP server for centralized robot communication.
 * 
 * <p>
 * Provides reliable message delivery for command and control scenarios.
 * </p>
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.0.0
 */
public class TcpServer extends AbstractNetworkNode {

    private static final Logger logger = LoggerFactory.getLogger(TcpServer.class);
    private static final int MAX_MESSAGE_SIZE = 10 * 1024 * 1024; // 10MB limit
    private static final int MAX_WORKERS = 64;
    private static final int CLIENT_SO_TIMEOUT_MS = 30_000;

    private final int port;
    private final ObjectMapper mapper = new ObjectMapper();
    private ServerSocket serverSocket;
    private final Map<String, ClientConnection> clients = new ConcurrentHashMap<>();
    private final ExecutorService acceptExecutor;
    private volatile boolean running = false;

    /**
     * Creates a TCP server.
     * 
     * @param nodeId the server node ID
     * @param port   the port to listen on
     */
    public TcpServer(String nodeId, int port) {
        super(nodeId);
        this.port = port;
        this.acceptExecutor = Executors.newFixedThreadPool(MAX_WORKERS, r -> {
            Thread t = new Thread(r, "TcpServer-" + nodeId);
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    protected void doStart() throws LifecycleException {
        try {
            serverSocket = new ServerSocket(port);
            running = true;

            acceptExecutor.submit(this::acceptLoop);

            logger.info("[{}] TCP server started on port {}", System.currentTimeMillis(), port);
        } catch (IOException e) {
            throw new LifecycleException("Failed to start TCP server", e);
        }
    }

    /**
     * Accept loop for incoming connections.
     */
    private void acceptLoop() {
        while (running && serverSocket != null && !serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                acceptExecutor.submit(() -> handleClient(socket));
            } catch (IOException e) {
                if (running) {
                    logger.error("[{}] Accept error: {}", System.currentTimeMillis(), e.getMessage());
                }
            }
        }
    }

    /**
     * Handles a client connection.
     */
    private void handleClient(Socket socket) {
        String clientId = null;
        ClientConnection conn = null;
        try {
            socket.setSoTimeout(CLIENT_SO_TIMEOUT_MS);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            // Wait for connect message
            Message connectMsg = readMessage(in);
            if (connectMsg == null || connectMsg.getType() != MessageType.CONNECT || connectMsg.getSourceId() == null) {
                socket.close();
                return;
            }

            clientId = connectMsg.getSourceId();
            conn = new ClientConnection(clientId, socket, out);
            clients.put(clientId, conn);
            addPeer(clientId);

            // Send ack
            NetworkMessage ack = NetworkMessage.create(MessageType.CONNECT_ACK, getNodeId(), clientId);
            writeMessage(out, ack);

            logger.info("[{}] Client connected: {}", System.currentTimeMillis(), clientId);

            // Read loop
            while (running && socket.isConnected() && !socket.isClosed()) {
                Message msg = readMessage(in);
                if (msg == null)
                    break;

                dispatchMessage(msg);

                // Forward to target if specified
                String targetId = msg.getTargetId();
                if (!msg.isBroadcast() && targetId != null && !getNodeId().equals(targetId)) {
                    ClientConnection target = clients.get(targetId);
                    if (target != null) {
                        writeMessage(target.out, msg);
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("[{}] Client handler error: {}", System.currentTimeMillis(), e.getMessage());
        } finally {
            try {
                if (!socket.isClosed()) {
                    socket.close();
                }
            } catch (IOException ignored) {
            }
            if (clientId != null && conn != null) {
                if (clients.remove(clientId, conn)) {
                    removePeer(clientId);
                }
            }
        }
    }

    @Override
    public boolean send(Message message) {
        if (message == null || message.getTargetId() == null) {
            return false;
        }
        ClientConnection conn = clients.get(message.getTargetId());
        if (conn != null) {
            try {
                writeMessage(conn.out, message);
                return true;
            } catch (IOException e) {
                logger.error("[{}] Send failed: {}", System.currentTimeMillis(), e.getMessage());
            }
        }
        return false;
    }

    @Override
    public void broadcast(Message message) {
        for (ClientConnection conn : clients.values()) {
            try {
                writeMessage(conn.out, message);
            } catch (IOException e) {
                logger.error("[{}] Broadcast failed to {}: {}",
                        System.currentTimeMillis(), conn.clientId, e.getMessage());
            }
        }
    }

    @Override
    public boolean connectTo(String address) {
        return false; // Server doesn't connect to others
    }

    @Override
    public boolean isConnected() {
        return running && serverSocket != null && !serverSocket.isClosed();
    }

    @Override
    public void disconnect() {
        running = false;

        for (ClientConnection conn : clients.values()) {
            try {
                conn.socket.close();
            } catch (IOException ignored) {
            }
        }
        clients.clear();

        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }

        acceptExecutor.shutdownNow();
    }

    /**
     * Gets the port.
     */
    public int getPort() {
        return port;
    }

    /**
     * Gets the number of connected clients.
     */
    public int getClientCount() {
        return clients.size();
    }

    private Message readMessage(DataInputStream in) throws IOException {
        try {
            int length = in.readInt();
            if (length <= 0 || length > MAX_MESSAGE_SIZE) {
                throw new IOException("Invalid message length: " + length);
            }
            byte[] bytes = in.readNBytes(length);
            if (bytes.length < length) {
                return null;
            }
            return mapper.readValue(bytes, NetworkMessage.class);
        } catch (EOFException | SocketException e) {
            return null;
        }
    }

    private void writeMessage(DataOutputStream out, Message msg) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(msg);
        synchronized (out) {
            out.writeInt(bytes.length);
            out.write(bytes);
            out.flush();
        }
    }

    /**
     * Client connection holder.
     */
    private static class ClientConnection {
        final String clientId;
        final Socket socket;
        final DataOutputStream out;

        ClientConnection(String clientId, Socket socket, DataOutputStream out) {
            this.clientId = clientId;
            this.socket = socket;
            this.out = out;
        }
    }
}
