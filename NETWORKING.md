# JRobotics v2 — Networking & Communication Architecture

## Overview

This document outlines the networking subsystem of **JRobotics v2**, covering socket architecture, secure wire protocols, peer-to-peer swarm synchronization, remote teleoperation, and external IoT/ROS bridges.

---

## 1. Network Subsystem Architecture

The `jrobotics-network` module provides low-latency, security-hardened communications designed for both embedded robotics (Raspberry Pi, Jetson) and multi-robot simulation clusters.

```
┌────────────────────────────────────────────────────────────────────────┐
│                        High-Level Robot Services                       │
│    (RemoteMaster/Slave, Swarm DSM, Federated Learning, OTA Updates)    │
├────────────────────────────────────────────────────────────────────────┤
│                       Security & Access Control Layer                  │
│   (TLS 1.3 Transport, PBKDF2 + RBAC Auth, Constant-Time Verification)  │
├────────────────────────────────────────────────────────────────────────┤
│                       Wire Protocol & Serialization                    │
│      (Length-Prefixed Jackson JSON Framing, Bounded Packet Allocator)  │
├───────────────────────────────────┬────────────────────────────────────┤
│       Bounded TCP Server/Client   │        UDP Peer / Multicast        │
│    (Point-to-Point Streaming)     │      (Swarm Discovery & DSM)       │
└───────────────────────────────────┴────────────────────────────────────┘
```

---

## 2. Wire Protocol & Framing

To prevent Java Native Deserialization Remote Code Execution (RCE, CWE-502) and memory-exhaustion Denial of Service (DoS), all TCP and UDP messages use structured Jackson JSON framing:

### 2.1 Packet Frame Format

```
+--------------------------+-------------------------------------------+
| Length Header (4 Bytes)  | Payload (JSON UTF-8 String, Max 10 MB)    |
| Big-Endian 32-bit int    | {"type":"...","sourceId":"...","payload":}|
+--------------------------+-------------------------------------------+
```

1. **Header**: 4-byte integer indicating the payload length in bytes.
2. **Payload Protection**: Allocator bounds reject any packet claiming $\le 0$ or $> 10\text{ MB}$ before reading data into memory; client sockets enforce read timeouts (`30 s`) and bounded worker pools (`MAX_WORKERS = 64`).
3. **Data Mapping**: Deserialized directly into `NetworkMessage` via Jackson `ObjectMapper`, preserving original `timestamp` and `sequenceNumber` fields for reliable `RemoteMaster`/`RemoteSlave` request-response correlation.

---

## 3. Security & Cryptographic Controls

### 3.1 Transport Layer Security (TLS 1.3)
`TLSConfig` and `SecureTransport` provision SSL/TLS sockets:
- Enforces `TLSv1.3` / `TLSv1.2` and supports mutual authentication (mTLS via `.clientAuth(true)`).
- Applies `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")` for automated TLS hostname verification (mitigating CWE-297 man-in-the-middle attacks) and socket timeouts prior to handshake.

### 3.2 Password Hashing & Side-Channel Resistant Auth (RBAC)
`AuthenticationService` and `RBACManager` manage credentials, session tokens, and roles:
- Salted `PBKDF2WithHmacSHA256` password hashing (16-byte `SecureRandom` salt, 120,000 iterations).
- Constant-time equality checks using `MessageDigest.isEqual()` for both password and token verification (CWE-208).
- Role-Based Access Control with default roles: `ADMIN`, `OPERATOR`, `VIEWER`, and `GUEST`.

### 3.3 Hardened Over-The-Air (OTA) Updates
`OTAUpdateManager` manages remote firmware updates:
- **HTTPS & SSRF Protection**: Enforces `https://` (allowing `http://localhost` only for local development) and verifies that download URLs match the configured update server host.
- **Bounded Downloads**: Caps `version.json` metadata at 1 MB and firmware images at 100 MB with connect/read timeouts.
- **Sandbox Isolation**: Canonical path containment validation prevents directory traversal (CWE-22).
- **Constant-Time SHA-256 Verification**: Streaming SHA-256 computation compared with `MessageDigest.isEqual()`.
- **Backup & Rollback**: Automatic backup of `current.bin` to `backup.bin` with `rollback()` support.

### 3.4 Hardened Telemetry Dashboard
`DashboardServer` serves an embedded HTML5/Canvas dashboard (HTTP on `port`, WebSocket on `port + 1`):
- Binds to `127.0.0.1` by default (configurable via `new DashboardServer(bindHost, port)`).
- Bounded HTTP request-line reading (4 KB max), 5 s socket timeout (anti-Slowloris), bounded HTTP worker pool, and `X-Content-Type-Options: nosniff` / `X-Frame-Options: DENY` headers.
- Safe DOM construction using `document.createElement()` and `.textContent` (no `innerHTML` interpolation, preventing DOM XSS).

---

## 4. Swarm & Distributed Systems

### 4.1 Distributed Shared Memory (DSM)
`DistributedSharedMemory` synchronizes a key-value state table across a fleet of robots:
- **Multicast Transport**: UDP Multicast group (`230.0.0.1:9999` by default) with daemon broadcaster threads.
- **Conflict Resolution**: Last-Write-Wins (LWW) using monotonic entry timestamps.

### 4.2 Federated Swarm Learning
`FederatedLearningCoordinator` coordinates distributed model training across peer robots over DSM:
- Collects local gradient updates (`gradient/<robotId>`), rejecting non-finite or dimension-mismatched payloads.
- Executes Federated Averaging (FedAvg) and publishes updated global weights (`model/global`).

---

## 5. Transport Protocols Comparison

| Transport | Implementation | Latency (LAN) | Overhead | Best Use Case |
| :--- | :--- | :--- | :--- | :--- |
| **TCP (JSON + TLS)** | `TcpServer` / `TcpClient` / `SecureTransport` | $< 1.0\text{ ms}$ | Low (JSON) | Telemetry, Teleoperation, Mission control |
| **UDP Peer / Multicast** | `UdpPeerNode` / `DistributedSharedMemory` | $< 0.3\text{ ms}$ | Minimal | Swarm discovery, Broadcast state sync |
| **WebSocket / HTTP** | `DashboardServer` | $1.5 - 3.0\text{ ms}$ | Moderate | Browser UI, Telemetry visualization |
| **MQTT** | `MqttBridge` | $5.0 - 15.0\text{ ms}$ | Minimal | IoT gateways and cloud messaging |
| **ROS 2 DDS** | `Ros2Bridge` | $< 1.0\text{ ms}$ | Low | ROS 2 ecosystem interoperability |

---

## 6. Code Example: TCP Client & Mutual TLS Setup

```java
import org.jrobotics.network.MessageType;
import org.jrobotics.network.NetworkMessage;
import org.jrobotics.network.security.SecureTransport;
import org.jrobotics.network.security.TLSConfig;
import org.jrobotics.network.server.TcpClient;
import java.util.Map;

// 1. Configure mutual TLS 1.3
TLSConfig tls = TLSConfig.builder()
        .keystorePath("/etc/jrobotics/certs/client-keystore.p12")
        .keystorePassword("SecretClientPass")
        .truststorePath("/etc/jrobotics/certs/truststore.p12")
        .truststorePassword("SecretTrustPass")
        .clientAuth(true)
        .build();

SecureTransport secureTransport = new SecureTransport(tls);
secureTransport.initialize();

// 2. Connect TCP client to robot server
TcpClient client = new TcpClient("operator-1");
client.registerHandler(MessageType.TELEMETRY, msg ->
        System.out.println("Received telemetry from " + msg.getSourceId()));
client.initialize();
client.start();
client.connectTo("127.0.0.1:8443");

// 3. Send velocity command
client.send(NetworkMessage.command(
        "operator-1", "scout-1", "velocity", Map.of("linear", 0.75, "angular", -0.2)));
```

---

*Networking Specification Version 2.0.0 — Updated: December 2026*
