# JRobotics v2 Architecture

This document provides a technical breakdown of the architecture, design principles, module responsibilities, concurrency model, and security guarantees of the **JRobotics v2** framework.

---

## 1. Architectural Principles

1. **Strict Modularity**: Each of the 13 submodules maintains explicit boundaries and minimal coupling. Applications can depend only on the modules they require (e.g., pure simulation vs. hardware HAL).
2. **Deterministic Atomic Lifecycle**: Every active component and robot implements uniform lifecycle transitions (`CREATED`, `INITIALIZED`, `STARTED`, `RUNNING`, `PAUSED`, `STOPPED`, `DESTROYED`) guarded by atomic `AtomicReference.compareAndSet()` operations.
3. **Hardware Independence**: High-level algorithms (SLAM, A*, DWA, PID, Behavior Trees, IK) operate on pure domain abstractions (`Pose2D`, `Vector3`, `Sensor<T>`, `Actuator<C>`), decoupled from physical buses.
4. **Security by Design**: Defense against network and persistence vulnerabilities — zero native Java deserialization (CWE-502), salted PBKDF2 password hashing, constant-time token/checksum comparisons (CWE-208), TLS 1.3 hostname verification (CWE-297), OTA HTTPS/SSRF and path-traversal guards (CWE-22), and XSS-safe / Slowloris-protected dashboard HTTP handling.
5. **Real-Time Efficiency**: Zero-allocation pooling (`Vector3Pool` with `AtomicBoolean` double-release protection) for high-frequency loops ($60\text{ Hz} - 1000\text{ Hz}$), concurrent collections, and dedicated worker pools (`RobotExecutors`).

---

## 2. Module Hierarchy & Dependencies

```
┌────────────────────────────────────────────────────────────────────────┐
│                              Applications                              │
│             (jrobotics-demo, jrobotics-cli, jrobotics-editor)          │
├────────────────────────────────────────────────────────────────────────┤
│                            jrobotics-robot                             │
│       (DifferentialDrive, RoboticArm + CCD IK, Humanoid, Adapters)     │
├──────────────┬──────────────┬──────────────┬─────────────┬─────────────┤
│  jrobotics-  │  jrobotics-  │  jrobotics-  │ jrobotics-  │ jrobotics-  │
│    sensor    │  actuator    │  processor   │   network   │   bridge    │
│  (LiDAR, IMU,│ (Motors,     │ (PID, SLAM,  │ (TLS, RBAC, │ (ROS 2,     │
│   EKF, Vosk) │  Servos)     │  A*, DJL, RL)│  DSM, OTA)  │  MQTT, IoT) │
├──────────────┴──────────────┴──────────────┴─────────────┴─────────────┤
│                          jrobotics-simulation                          │
│            (PhysicsWorld, Vector3Pool, Quadtree/Octree, 2D/3D)         │
├────────────────────────────────────────────────────────────────────────┤
│                             jrobotics-hal                              │
│            (GPIO, I2C, SPI, Serial, Pi4J & SimulatedHalProvider)       │
├────────────────────────────────────────────────────────────────────────┤
│                            jrobotics-core                              │
│       (Atomic Lifecycle, EventBus, RobotExecutors, Vector3, i18n)      │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Module Breakdown

### 3.1 `jrobotics-core`
Foundational abstractions, math primitives, and concurrency utilities:
- `Robot`, `Component`, `AbstractComponent`: Atomic CAS lifecycle state machine (`Lifecycle`, `LifecycleState`, `LifecycleException`).
- `EventBus` & `DefaultEventBus`: Thread-safe publish/subscribe supporting synchronous and asynchronous dispatch across full class and interface hierarchies.
- `RobotExecutors`: Dedicated thread pool factory (`sensorPool`, `controlPool`, `backgroundPool`, `parallelPool`, `scheduledPool`).
- `Vector3` & `DenavitHartenberg`: 3D vector record and DH kinematic transformation matrices.
- `I18n`: Multi-language diagnostic catalog (English, French, Spanish, German, Chinese).

### 3.2 `jrobotics-hal`
Hardware Abstraction Layer isolating peripheral access:
- Interfaces: `HalProvider`, `GpioPin`, `I2CBus`, `I2CDevice`, `SpiBus`, `SpiDevice`, `SerialPort`.
- Implementations: `Pi4JProvider` (Raspberry Pi GPIO) and `SimulatedHalProvider` (complete virtual HAL suite for desktop simulation and automated tests).

### 3.3 `jrobotics-sensor`
Sensory acquisition and state estimation:
- **Range & Spatial**: `LidarSensor` (`LidarScan`, `LidarPoint`), `UltrasonicSensor`.
- **Inertial & Environmental**: `ImuSensor` (`ImuData`), `Thermometer`, `DS18B20`.
- **Vision & Voice**: `OpenCVCamera` (JavaCV/OpenCV with safe snapshot path validation and native `Mat` cleanup), `VoskVoiceSensor` (offline speech recognition with synchronized native shutdown).
- **Sensor Fusion**: `KalmanFilter1D`, `ExtendedKalmanFilter` (Gauss-Jordan inversion), `ComplementaryFilter` (wrapped angular innovation), `ParticleFilter` (low-variance resampling), `FusedPose`, `SensorFusion`.

### 3.4 `jrobotics-actuator`
Actuation primitives and safety interlocks:
- `AbstractActuator`: Command execution, async dispatch, `emergencyStop()` / `resetEmergencyStop()`, separated from normal lifecycle `stop()`.
- `Motor` & `MotorCommand`: Normalized speed control `[-1.0, 1.0]` with atomic encoder tick tracking (`AtomicLong`).
- `Servo`, `ServoCommand`, `ServoBank`, `AbstractServoBank`: Angular position control and pulse-width conversion with range validation.

### 3.5 `jrobotics-processor`
Control loops, navigation, SLAM, AI, RL, and swarm intelligence:
- **Closed-Loop Control**: `PIDController` (anti-windup clamping, derivative-on-measurement, low-pass derivative filter, first-call kick guard).
- **Navigation**: `AStarPathPlanner` (heap-safe priority updates, diagonal corner-cutting guard), `DynamicWindowApproach` (bounded clearance horizon), `RRTPathPlanner`, `GoToGoalProcessor`, `Pose2D`.
- **SLAM**: `OccupancyGridSLAM` (log-odds updates with bounded Bresenham ray-casting), `FastSLAMProcessor`.
- **Deep Learning & Vision**: `DeepLearningProcessor` (DJL / PyTorch / ONNX), `ObjectDetectionProcessor` (YOLO / SSD).
- **Reinforcement Learning**: `DQNAgent` (O(1) ring-buffer replay, Jackson JSON persistence), `PPOAgent` (clipped surrogate policy gradient, GAE, horizon cap, Jackson JSON persistence).
- **Behavior Trees**: `BehaviorTree`, `Sequence`, `Selector`, `Action`, `Condition`, `BehaviorContext`.
- **Multi-Robot & Swarm**: `SwarmController` (Boids flocking), `FormationController`, `HiveMindController`, `FederatedLearningCoordinator` (FedAvg with finite/dimension validation).

### 3.6 `jrobotics-simulation`
Real-time physics and 2D/3D visualizers:
- `PhysicsWorld`, `PhysicsBody`, `DefaultPhysicsEngine`, `SimulationRunner`: Thread-safe physics stepping with atomic step counters and `CopyOnWriteArrayList` collision listeners.
- `EnvironmentBuilder`: Segmented arena walls, obstacles, and robot spawning.
- `Vector3Pool`: Zero-allocation vector recycling with `AtomicBoolean` double-release protection.
- Spatial partitioning: `Quadtree` and `Octree`.
- Renderers: `ConsoleVisualizer`, `Swing2DVisualizer`, `JavaFX2DVisualizer`, `JMonkey3DVisualizer`.

### 3.7 `jrobotics-network` & Security Architecture
Hardened communication and telemetry primitives:
- `TcpServer`, `TcpClient`, `UdpPeerNode`: Bounded Jackson JSON framing (`NetworkMessage` preserving `timestamp`/`sequenceNumber`), bounded worker pools, socket read timeouts, and clean disconnect resource cleanup.
- `TLSConfig` & `SecureTransport`: TLS 1.3/1.2 enforcement with `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")` (CWE-297).
- `AuthenticationService` & `RBACManager`: Salted `PBKDF2WithHmacSHA256` password hashing, timing-resistant verification (`MessageDigest.isEqual`, CWE-208), and role-based permissions (`ADMIN`, `OPERATOR`, `VIEWER`, `GUEST`).
- `DistributedSharedMemory` (DSM): Multicast UDP swarm key-value state table with LWW timestamps.
- `OTAUpdateManager`: HTTPS/SSRF validation, Jackson JSON metadata parsing, bounded firmware download sizes, constant-time SHA-256 verification, and path-traversal prevention (CWE-22).
- `DashboardServer`: Loopback-bound (`127.0.0.1`) HTTP + WebSocket telemetry server with bounded HTTP request-line parsing, bounded worker pool, security headers, and XSS-safe DOM updates.

### 3.8 `jrobotics-robot`
Ready-to-use robot platforms and kinematics:
- `AbstractRobot`: Atomic CAS lifecycle coordination and fail-safe component shutdown.
- `DifferentialDriveRobot`: Differential kinematics and safe odometry integration.
- `RoboticArm` & `CcdInverseKinematicsSolver`: Multi-link manipulator and Cyclic Coordinate Descent IK.
- `HumanoidRobot` & `WalkingEngine`: Bipedal gait primitives.
- Hardware adapters: `TurtleBot3Adapter`, `Create3Adapter`, `ArduinoRobotAdapter`, `RaspberryPiRobotAdapter`.

### 3.9 `jrobotics-bridge`
External ecosystem interoperability:
- `Ros2Bridge` & `Ros2Messages`: ROS 2 DDS bridge via `jros2client` with cached per-topic publishers.
- `MqttBridge`: Eclipse Paho MQTT client with connection timeout and topic-injection validation.
- `DigitalTwinAgent`: Cloud device-shadow synchronization prototype (AWS IoT).

---

## 4. Threading & Concurrency Model

```
┌────────────────────────────────────────────────────────┐
│                  Main Application Loop                 │
│               (Orchestration & High-Level AI)          │
├────────────────────────────────────────────────────────┤
│  RobotExecutors.sensorPool  │ RobotExecutors.controlPool│
│ (LiDAR, IMU, Camera @ Hz)   │ (PID, PWM, Motors @ 100Hz)│
├────────────────────────────────────────────────────────┤
│       DefaultEventBus Worker Pool (Async Dispatch)     │
├────────────────────────────────────────────────────────┤
│   Network Bounded Workers   │   SimulationRunner Loop  │
│  (TCP/UDP/HTTP/WebSocket)   │   (Fixed delta-T tick)   │
└────────────────────────────────────────────────────────┘
```

Shared state across threads relies on:
1. Lock-free atomics (`AtomicReference`, `AtomicBoolean`, `AtomicLong`) for lifecycle states, pool ownership, and counters.
2. Concurrent collections (`ConcurrentHashMap`, `CopyOnWriteArrayList`, `ArrayBlockingQueue`).
3. Explicit synchronization on native/hardware handles (`OpenCVCamera`, `FederatedLearningCoordinator`).

---

## 5. Security Guarantees Summary

| Vulnerability Vector | Defense Implementation in JRobotics v2 |
| :--- | :--- |
| **Insecure Deserialization (CWE-502)** | Native Java `ObjectInputStream` eliminated across networking (`TcpServer`/`TcpClient`/`UdpPeerNode`) and RL model persistence (`DQNAgent`/`PPOAgent`); replaced with typed Jackson JSON parsing and size bounds. |
| **Weak Password Storage (CWE-916)** | `AuthenticationService` hashes passwords with salted `PBKDF2WithHmacSHA256` (16-byte `SecureRandom` salt, 120,000 iterations). |
| **Timing Side-Channel Attacks (CWE-208)** | Token, password, and OTA checksum comparisons use constant-time `MessageDigest.isEqual()`. |
| **Improper TLS Hostname Verification (CWE-297)** | `SecureTransport` explicitly enforces TLS 1.3/1.2 and `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")`. |
| **Path Traversal & SSRF (CWE-22 / CWE-918)** | `OTAUpdateManager` enforces HTTPS + host matching, size limits, and canonical path containment; `OpenCVCamera`, `DQNAgent`, `PPOAgent`, and `VoskVoiceSensor` validate file paths. |
| **DOM XSS & Slowloris DoS** | `DashboardServer` binds to `127.0.0.1` by default, builds DOM nodes via `textContent` (no `innerHTML`), enforces bounded HTTP request lines (4 KB), 5s socket timeouts, and bounded worker pools. |
| **MQTT Topic Injection** | `MqttBridge` validates `clientId` and subtopics against a strict alphanumeric/path allowlist, rejecting `+` and `#` wildcards. |

---

*Document version: 2.0.0 — Updated: December 2026*
