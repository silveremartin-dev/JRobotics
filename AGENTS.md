# AGENTS.md — JRobotics v2 Developer & AI Agent Guidelines

> **Target Audience:** Autonomous AI coding agents (Antigravity, Gemini, Claude, Cursor, Copilot, etc.) and human contributors collaborating on the **JRobotics v2** repository.

---

## 1. Project Overview & Tech Stack

**JRobotics v2** is a modular, high-performance, and secure general-purpose robotics framework and API for **Java 21+**.

- **Language & Runtime:** Java 21 LTS (`record`, sealed interfaces, pattern matching, modern concurrency).
- **Build System:** Apache Maven (Multi-module hierarchy with 13 submodules + parent POM).
- **Core Dependencies:**
  - **Logging:** SLF4J 2.0.x + Logback 1.4.x
  - **JSON Processing:** Jackson 2.16.x
  - **Hardware / HAL:** Pi4J (Raspberry Pi), JSerialComm (USB/UART Serial)
  - **AI / ML / Computer Vision:** Deep Java Library (DJL 0.26.x - PyTorch / ONNX / TensorFlow), Vosk (Speech recognition)
  - **3D Physics / Simulation:** JMonkeyEngine 3.6.x (`jme3-core`, `jme3-bullet`)
  - **Boilerplate Reduction:** Project Lombok 1.18.x
  - **Testing & Benchmarks:** JUnit 5.10.x, Mockito 5.8.x, JMH 1.37.x, JaCoCo 0.8.x

---

## 2. Module Architecture & Boundaries

The codebase is organized into strict, decoupled layers. Agents must respect module boundaries and avoid introducing cyclic or improper dependencies.

```
┌────────────────────────────────────────────────────────────────────────┐
│                              Applications                              │
│             (jrobotics-demo, jrobotics-cli, jrobotics-editor)          │
├────────────────────────────────────────────────────────────────────────┤
│                            jrobotics-robot                             │
│       (Mobile Platforms, RoboticArm Manipulators, CCD IK Solver)       │
├──────────────┬──────────────┬──────────────┬─────────────┬─────────────┤
│  jrobotics-  │  jrobotics-  │  jrobotics-  │ jrobotics-  │ jrobotics-  │
│    sensor    │  actuator    │  processor   │   network   │   bridge    │
│  (LiDAR, IMU,│ (Motors,     │ (SLAM, AI,   │ (TLS, Swarm,│ (ROS 2,     │
│   EKF, Vosk) │  Servos, PID)│  A*, DJL)    │  DSM, OTA)  │  MQTT, IoT) │
├──────────────┴──────────────┴──────────────┴─────────────┴─────────────┤
│                          jrobotics-simulation                          │
│               (Rigid Body Physics, Vector3Pool, 2D/3D UI)               │
├────────────────────────────────────────────────────────────────────────┤
│                             jrobotics-hal                              │
│            (GPIO, I2C, SPI, Serial, Pi4J, JSerialComm Drivers)         │
├────────────────────────────────────────────────────────────────────────┤
│                            jrobotics-core                              │
│           (Lifecycle, EventBus, Concurrency, Context, i18n)            │
└────────────────────────────────────────────────────────────────────────┘
```

### Module Responsibilities

1. **`jrobotics-core`**: Base abstractions (`Robot`, `Component`, `AbstractComponent`, `Lifecycle`, `EventBus`, `DefaultEventBus`, `RobotExecutors`, `I18n`, `Vector3`, `DenavitHartenberg`).
2. **`jrobotics-hal`**: Hardware Abstraction Layer for GPIO, I2C, SPI, UART (`Pi4JProvider` and `SimulatedHalProvider` for mock execution).
3. **`jrobotics-sensor`**: Sensor drivers (`LidarSensor`, `ImuSensor`, `UltrasonicSensor`, `DS18B20`, `OpenCVCamera`, `VoskVoiceSensor`) and state filters (`KalmanFilter1D`, `ExtendedKalmanFilter`, `ComplementaryFilter`, `ParticleFilter`).
4. **`jrobotics-actuator`**: Motion actuators (`Motor`, `MotorCommand`, `Servo`, `ServoCommand`, `ServoBank`, `AbstractServoBank`) with emergency stop interlocks.
5. **`jrobotics-processor`**: Closed-loop control (`PIDController`), navigation (`AStarPathPlanner`, `DynamicWindowApproach`, `RRTPathPlanner`, `Pose2D`), SLAM (`FastSLAMProcessor`, `OccupancyGridSLAM`), Deep Learning (`DeepLearningProcessor`, `ObjectDetectionProcessor`), RL (`DQNAgent`, `PPOAgent`), Behavior Trees, and Swarm/Federated Learning.
6. **`jrobotics-simulation`**: Physics world (`PhysicsWorld`, `DefaultPhysicsEngine`, `SimulationRunner`), zero-allocation pooling (`Vector3Pool`), spatial indices (`Quadtree`, `Octree`), and visualizers (`ConsoleVisualizer`, `Swing2DVisualizer`, `JavaFX2DVisualizer`, `JMonkey3DVisualizer`).
7. **`jrobotics-network`**: Hardened TCP/UDP JSON messaging (`TcpServer`, `TcpClient`, `UdpPeerNode`), TLS 1.3 (`TLSConfig`, `SecureTransport`), PBKDF2 + constant-time RBAC (`AuthenticationService`, `RBACManager`), Swarm DSM (`DistributedSharedMemory`), secure OTA (`OTAUpdateManager`), and WebSocket dashboard (`DashboardServer`).
8. **`jrobotics-robot`**: Robot assemblies (`DifferentialDriveRobot`, `RoboticArm` with `CcdInverseKinematicsSolver`, `HumanoidRobot`, `WalkingEngine`, and TurtleBot3/Create3/Arduino/RaspberryPi adapters).
9. **`jrobotics-bridge`**: External ecosystem connectors (`Ros2Bridge`, `MqttBridge`, `DigitalTwinAgent`).
10. **`jrobotics-cli`**: Command-line diagnostic and monitoring tool (`JRobotCLI`).
11. **`jrobotics-editor`**: JavaFX visual designer (`RobotEditor`).
12. **`jrobotics-benchmark`**: JMH microbenchmarks for latency and throughput measurement.
13. **`jrobotics-demo`**: Integration showcases (`DashboardDemo`, `VisualSimulationDemo`, `Visual3DDemo`, `RobotDemo`, `DigitalTwinDemo`).

---

## 3. Essential Commands & Development Workflows

### Build & Compile
```bash
# Clean and compile all modules
mvn clean compile

# Full build and install without running tests
mvn clean install -DskipTests

# Build a single module (e.g., core)
mvn clean install -pl jrobotics-core -am
```

### Testing
```bash
# Run all unit tests
mvn test

# Run tests for a specific module
mvn test -pl jrobotics-sensor

# Run a specific test class
mvn test -Dtest=ExtendedKalmanFilterTest

# Generate JaCoCo code coverage report
mvn jacoco:report
```

### Javadoc & Documentation
```bash
# Generate aggregated Javadoc documentation
mvn javadoc:aggregate
```

### Benchmarks & Demos
```bash
# Run JMH benchmarks
mvn clean test-compile -pl jrobotics-benchmark
# Or via pre-configured scripts:
./run-benchmarks.sh       # Linux/macOS
run-benchmarks.bat        # Windows

# Run visual and 3D demos
./run-visual-demo.sh      # 2D visualizer demo
./run-3d-demo.sh          # JMonkeyEngine 3D demo
./run-dashboard-demo.sh   # Web dashboard demo
```

---

## 4. Coding Standards & Conventions

### 4.1 Java 21 Modern Idioms
- **Records:** Prefer immutable `record` declarations for telemetry frames, sensor readings, payloads, and DTOs (e.g., `LidarScan`, `Pose2D`).
- **Pattern Matching:** Utilize pattern matching for `instanceof` and `switch` expressions.
- **Sealed Interfaces:** Use sealed hierarchies where component states or AST nodes are finite (e.g., Behavior Tree nodes, AST commands).
- **Immutability:** Mark fields `final` wherever possible. Avoid mutable state unless performance-critical or encapsulated.
- **No Wildcard Imports:** Always use explicit class imports (avoid `import java.util.*;`).

### 4.2 Deterministic Lifecycle Management
All active components, controllers, and services MUST adhere to the standardized lifecycle states:
```
CREATED ──► INITIALIZED ──► STARTED ──► RUNNING ──► PAUSED ──► STOPPED ──► DESTROYED
```
- State transitions must use thread-safe atomic mechanics (`AtomicReference` / CAS operations).
- In `destroy()` / `stop()`, always release hardware descriptors, sockets, threads, and memory pools cleanly.

### 4.3 Concurrency & Thread Safety
- **No Unmanaged Threads:** NEVER spawn raw `new Thread()` instances. Always acquire executors via `RobotExecutors` (e.g., `RobotExecutors.sensorPool(n)`, `controlPool()`, `backgroundPool()`, `scheduledPool(n)`).
- **Event Bus:** Use `EventBus.publishAsync()` for non-blocking telemetry and event distribution. Handlers must be non-blocking or delegate heavy compute to worker pools.
- **Shared State:** Synchronize concurrent state using atomics (`AtomicBoolean`, `AtomicReference`, `DoubleAdder`), lock-free ring buffers, or fine-grained locks.

### 4.4 High-Frequency Performance & Zero-Allocation (Hot Loops)
High-frequency loops ($60\text{ Hz} - 1000\text{ Hz}$) such as physics steps, EKF updates, and kinematic solves must avoid GC pressure:
- **Object Pooling:** Use `Vector3Pool.acquire()` and `Vector3Pool.release(v)` for transient vector calculations in physics and kinematics.
- **Zero-Division & Floating-Point Protection:** Always guard against division by zero and `NaN`/`Infinity` in sensor fusion and motor speed ramp computations.
- **Avoid Stream allocations in hot paths:** Prefer indexed loops (`for (int i = 0; i < len; i++)`) in hot numerical loops over Java Streams.

### 4.5 Security Guidelines
- **No Java Native Deserialization:** NEVER use `ObjectInputStream` / `Serializable` (prevents CWE-502 RCE). Use Jackson JSON with strict size limits and length headers.
- **Constant-Time Verification:** Authentication tokens and cryptographic hashes must be compared with `MessageDigest.isEqual()` to prevent timing side-channel attacks (CWE-208).
- **Safe File Paths & OTA:** File handling, OTA updates, and uploads must validate canonical paths against a whitelist directory to eliminate Path Traversal vulnerabilities (CWE-22).
- **TLS Endpoint Identification:** All TLS client connections must set `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")` (CWE-297).
- **Anti-Slowloris / DoS:** Web and socket listeners must enforce socket read timeouts and maximum payload sizes.

### 4.6 Internationalization & Logging
- **Logging:** Use SLF4J (`LoggerFactory.getLogger(Class)`). Never use `System.out.println` or `e.printStackTrace()` in library code.
- **i18n:** Diagnostic messages and user-facing status logs should reference localized message keys via `I18n.get(key, args...)` where applicable.

---

## 5. Guidelines for Implementing New Features

When asked to implement a new feature or module:

1. **Locate the Proper Module:**
   - Physical sensor driver -> `jrobotics-sensor` (with virtual mock in `jrobotics-hal` / `jrobotics-sensor/src/test`).
   - Motion algorithm or motor controller -> `jrobotics-actuator`.
   - Algorithm, AI model, or planner -> `jrobotics-processor`.
   - Complete robot assembly -> `jrobotics-robot`.
   - Cloud / middleware bridge -> `jrobotics-bridge`.

2. **Provide Pure Interfaces & Mockable Abstractions:**
   - Never tie high-level robotics algorithms directly to physical hardware buses.
   - Always allow running in simulated or headless environments without physical devices connected.

3. **Write Unit Tests:**
   - Every new component must have a corresponding JUnit 5 test.
   - Use Mockito for hardware interfaces.
   - Test edge cases (disconnections, null data, boundary saturation, NaN inputs).

---

## 6. Pre-Commit / Pull Request Agent Checklist

Before completing any task, an AI agent must verify:

- [ ] **Compilation:** `mvn clean compile` succeeds with zero errors.
- [ ] **Tests Pass:** `mvn test` passes completely.
- [ ] **No Unchecked Exceptions:** All exceptions are caught, logged via SLF4J, or propagated cleanly as domain exceptions.
- [ ] **Resource Cleanup:** All opened streams, sockets, and executors are closed or managed by lifecycle methods.
- [ ] **Documentation:** Public methods have clear Javadoc, and any architectural modifications are reflected in `ARCHITECTURE.md` and `README.md`.
