# JRobotics v2

[![Build Status](https://github.com/silveremartin-dev/JRobotics/workflows/CI/badge.svg)](https://github.com/silveremartin-dev/JRobotics/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Java Version](https://img.shields.io/badge/Java-21%2B-blue)](https://openjdk.org/)
[![Modules](https://img.shields.io/badge/Modules-14-green)](pom.xml)
[![Security Audited](https://img.shields.io/badge/Security-Hardened%20%26%20Audited-success)](ARCHITECTURE.md#5-security-guarantees-summary)

**Modular, High-Performance, and Security-Hardened Robotics Framework & API for Java 21+**

JRobotics v2 is an end-to-end open-source robotics platform written in modern **Java 21**. It combines hardware abstraction, sensor fusion, kinematics, navigation & SLAM, deep learning / reinforcement learning, multi-robot swarm orchestration, 2D/3D simulation, and hardened networking into a cleanly decoupled multi-module Maven architecture.

---

## Visual Showcase

### Real-Time Web Telemetry Dashboard (`DashboardDemo`)
Live multi-robot telemetry streaming over WebSockets (`DashboardServer`) with a dark 2D coordinate grid, real-time pose/velocity cards, and heading indicators:

![JRobotics Real-Time Web Telemetry Dashboard](docs/images/dashboard-demo.png)

### 2D Physics Simulation & Trajectory Visualizer (`Swing2DVisualizer`)
Rigid-body simulation arena (`EnvironmentBuilder` + `PhysicsWorld`) with obstacle geometry, trajectory trail tracking, and live HUD:

![JRobotics 2D Physics Simulation](docs/images/simulation-2d-demo.png)

---

## Project Metrics

| Metric | Value |
|:---|:---|
| **Maven Modules** | 14 (13 submodules + parent POM) |
| **Java Source Files** | 214 files (193 main + 21 test) |
| **Lines of Code** | ~27,500 LOC |
| **Test & Benchmark Suites** | JUnit 5, Mockito, Awaitility, JMH Microbenchmarks |
| **Target Java Version** | Java 21 LTS (records, pattern matching, modern concurrency) |
| **License** | MIT Open Source |

---

## Key Features

### Core & Lifecycle (`jrobotics-core`)
- **Deterministic Atomic Lifecycle**: Uniform state machine (`CREATED`, `INITIALIZED`, `STARTED`, `RUNNING`, `PAUSED`, `STOPPED`, `DESTROYED`) using atomic CAS transitions (`AbstractComponent`, `Lifecycle`).
- **Asynchronous Event Bus**: Priority-ordered, hierarchy-aware publish/subscribe (`DefaultEventBus`) supporting both class and interface event subscriptions.
- **Dedicated Threading Infrastructure**: `RobotExecutors` (`sensorPool`, `controlPool`, `backgroundPool`, `parallelPool`, `scheduledPool`).
- **3D Math & Kinematics Primitives**: Immutable `Vector3` record and `DenavitHartenberg` forward-kinematics transforms.
- **Internationalization (`I18n`)**: Localized diagnostics and logs (English, French, Spanish, German, Chinese).

### Hardware Abstraction Layer (`jrobotics-hal`)
- **Unified Bus Interfaces**: `GpioPin`, `I2CBus`, `I2CDevice`, `SpiBus`, `SpiDevice`, and `SerialPort`.
- **Drivers & Simulation**: Raspberry Pi GPIO support via `Pi4JProvider`, plus complete `SimulatedHalProvider` mocks (`SimulatedGpioPin`, `SimulatedI2CBus`, `SimulatedSpiBus`, `SimulatedSerialPort`) for headless testing and desktop development.

### Sensors & State Estimation (`jrobotics-sensor`)
- **Sensors**: 2D LiDAR (`LidarSensor`, `LidarScan`), `UltrasonicSensor`, 9-DoF `ImuSensor`, `DS18B20` one-wire temperature sensor, `OpenCVCamera` (JavaCV/OpenCV), and `VoskVoiceSensor` (offline speech recognition).
- **Sensor Fusion**:
  - `KalmanFilter1D` for linear single-variable filtering.
  - Multi-dimensional `ExtendedKalmanFilter` (EKF) with Gauss-Jordan matrix inversion.
  - `ComplementaryFilter` with wrapped angular innovation (prevents $\pm\pi$ attitude flips).
  - `ParticleFilter` (Sequential Monte Carlo localization) with low-variance resampling.

### Actuators (`jrobotics-actuator`)
- **Motors**: `Motor` and `MotorCommand` with normalized speed control, encoder tick tracking (`AtomicLong`), and distance feedback.
- **Servos**: `Servo`, `ServoCommand`, `ServoBank`, and `AbstractServoBank` for position-controlled multi-channel articulation.
- **Safety**: Distinct normal stop and `emergencyStop()` / `resetEmergencyStop()` interlocks.

### AI, Control, Navigation & SLAM (`jrobotics-processor`)
- **Closed-Loop Control**: `PIDController` with anti-windup integral clamping, derivative-on-measurement, low-pass derivative filtering, and first-step kick prevention.
- **Path Planning & Navigation**:
  - `AStarPathPlanner`: 4/8-connected grid search with diagonal corner-cutting prevention.
  - `DynamicWindowApproach` (DWA): velocity-space local obstacle avoidance.
  - `RRTPathPlanner`: Rapidly-exploring Random Trees (RRT*).
  - `GoToGoalProcessor` & `Pose2D` record.
- **SLAM**:
  - `OccupancyGridSLAM`: 2D log-odds occupancy grid with bounded Bresenham ray-casting.
  - `FastSLAMProcessor`: particle-based SLAM processor.
- **Deep Learning & Computer Vision**:
  - `DeepLearningProcessor` (DJL / PyTorch / ONNX inference).
  - `ObjectDetectionProcessor` (YOLO / SSD bounding-box pipelines).
- **Reinforcement Learning**:
  - `DQNAgent`: Deep Q-Network with O(1) ring-buffer experience replay, target network soft updates, and safe Jackson JSON persistence.
  - `PPOAgent`: Actor-Critic Proximal Policy Optimization with clipped surrogate gradients, GAE, rollout horizon bounds, and safe Jackson JSON persistence.
- **Behavior Trees**: `BehaviorTree`, `Sequence`, `Selector`, `Action`, `Condition`, and thread-safe `BehaviorContext` blackboard.
- **Swarm & Multi-Robot**: `SwarmController` (Reynolds Boids flocking), `FormationController`, `HiveMindController`, and `FederatedLearningCoordinator` (FedAvg).

### Simulation & Physics (`jrobotics-simulation`)
- **Physics Engine**: `PhysicsWorld`, `PhysicsBody`, `DefaultPhysicsEngine`, `SimulationRunner`, `EnvironmentBuilder`, and spatial indices (`Quadtree`, `Octree`).
- **Zero-Allocation Pooling**: `Vector3Pool` with atomic `AtomicBoolean` double-release protection for GC-free hot loops.
- **Visualizers**: `ConsoleVisualizer` (ASCII), `Swing2DVisualizer`, `JavaFX2DVisualizer`, and `JMonkey3DVisualizer` (jME3 3D).

### Secure Networking & Telemetry (`jrobotics-network`)
- **Hardened Wire Protocol**: Length-prefixed Jackson JSON framing (`TcpServer`, `TcpClient`, `UdpPeerNode`, `NetworkMessage`) with 10 MB payload bounds, socket read timeouts, and zero native Java deserialization (CWE-502 safe).
- **TLS 1.3 & mTLS**: `TLSConfig` and `SecureTransport` enforcing TLS 1.3/1.2 and HTTPS endpoint hostname identification (CWE-297).
- **Authentication & RBAC**: `AuthenticationService` using salted `PBKDF2WithHmacSHA256` password hashing, constant-time token validation (`MessageDigest.isEqual`, CWE-208), and `RBACManager` roles (`ADMIN`, `OPERATOR`, `VIEWER`, `GUEST`).
- **Hardened OTA Updates**: `OTAUpdateManager` with HTTPS/SSRF validation, bounded response/firmware sizes, Jackson JSON metadata parsing, constant-time SHA-256 verification, and path-traversal sandboxing (CWE-22).
- **Swarm DSM & Telemetry Dashboard**: `DistributedSharedMemory` (UDP multicast LWW key-value store), `RemoteMaster`/`RemoteSlave`, and `DashboardServer` (loopback-bound by default, XSS-safe DOM rendering, bounded HTTP parsing).

### Robots & Kinematics (`jrobotics-robot`)
- **Mobile Platforms**: `DifferentialDriveRobot` with forward/inverse kinematics and odometry.
- **Manipulators**: `RoboticArm` with `CcdInverseKinematicsSolver` (Cyclic Coordinate Descent).
- **Humanoid**: `HumanoidRobot` and `WalkingEngine`.
- **Hardware Adapters**: `TurtleBot3Adapter`, `Create3Adapter`, `ArduinoRobotAdapter`, and `RaspberryPiRobotAdapter`.

### Bridges & Tooling (`jrobotics-bridge`, `jrobotics-cli`, `jrobotics-editor`, `jrobotics-benchmark`)
- **Ecosystem Bridges**: `Ros2Bridge` (DDS via `jros2client` with cached publishers), `MqttBridge` (Eclipse Paho with topic-injection guards), and `DigitalTwinAgent` (AWS IoT Shadow prototype).
- **Developer Tools**: `JRobotCLI` (Picocli CLI), `RobotEditor` (JavaFX visual designer), and JMH benchmarks (`Vector3Benchmark`, `PhysicsWorldBenchmark`, `SensorFusionBenchmark`, `BehaviorTreeBenchmark`).

---

## Quick Start

### Prerequisites
- **JDK 21+** (Eclipse Temurin or OpenJDK recommended)
- **Maven 3.9+**
- Git

### Build & Test

```bash
# Clone the repository
git clone https://github.com/silveremartin-dev/JRobotics.git
cd JRobotics/v2

# Build and install all 14 modules
mvn clean install -DskipTests

# Run the full test suite
mvn test
```

### Running Demos & Tools

```bash
# Real-time Web Telemetry Dashboard (http://localhost:8080)
./run-dashboard-demo.bat     # Windows
./run-dashboard-demo.sh      # Linux / macOS

# Console ASCII Physics Simulation
./run-visual-demo.bat        # Windows
./run-visual-demo.sh         # Linux / macOS

# JMonkeyEngine 3D Physics Simulation
./run-3d-demo.bat            # Windows
./run-3d-demo.sh             # Linux / macOS

# Core Robot Demo (lifecycle, sensors, actuators, navigation)
mvn exec:java -pl jrobotics-demo

# JavaFX Visual Robot Editor
mvn javafx:run -pl jrobotics-editor

# JMH Microbenchmarks
./run-benchmarks.bat         # Windows
./run-benchmarks.sh          # Linux / macOS
```

---

## Code Examples

### 1. Differential Drive Robot & A* Path Planning
```java
import org.jrobotics.processor.navigation.AStarPathPlanner;
import org.jrobotics.robot.wheeled.DifferentialDriveRobot;
import java.util.List;

// Create, initialize, and start a differential drive robot
DifferentialDriveRobot robot = new DifferentialDriveRobot("scout-1", "Scout-1", 0.30, 0.05);
robot.initialize();
robot.start();

// Plan an obstacle-free path on a 100x100 grid
AStarPathPlanner planner = new AStarPathPlanner(100, 100);
planner.setObstacle(20, 20, true);
List<int[]> path = planner.findPath(0, 0, 45, 80);

// Command velocity and integrate odometry
robot.setVelocity(0.5, 0.0); // 0.5 m/s forward
robot.updateOdometry(0.1);   // 100 ms step
robot.stop();
robot.shutdown();
```

### 2. Robotic Arm Inverse Kinematics (CCD)
```java
import org.jrobotics.core.math.Vector3;
import org.jrobotics.robot.manipulator.CcdInverseKinematicsSolver;
import java.util.List;

// 3-link planar manipulator (lengths in meters)
CcdInverseKinematicsSolver solver = new CcdInverseKinematicsSolver(
        List.of(1.0, 0.8, 0.5), 100, 0.001);

double[] jointAngles = solver.solvePosition(new Vector3(1.2, 0.5, 0.0));
```

### 3. Secure Networking & TLS Configuration
```java
import org.jrobotics.network.MessageType;
import org.jrobotics.network.NetworkMessage;
import org.jrobotics.network.security.SecureTransport;
import org.jrobotics.network.security.TLSConfig;
import org.jrobotics.network.server.TcpClient;
import org.jrobotics.network.server.TcpServer;
import java.util.Map;

// Start a length-prefixed JSON TCP server & client
TcpServer server = new TcpServer("base-station", 8443);
server.initialize();
server.start();

TcpClient client = new TcpClient("scout-1");
client.initialize();
client.start();
client.connectTo("127.0.0.1:8443");
client.send(NetworkMessage.create(
        MessageType.TELEMETRY, "scout-1", "base-station", Map.of("battery", 98.5)));

// Mutual TLS 1.3 socket factory configuration
TLSConfig tls = TLSConfig.builder()
        .keystorePath("keystore.p12")
        .keystorePassword("changeit")
        .truststorePath("truststore.p12")
        .truststorePassword("changeit")
        .clientAuth(true)
        .build();
SecureTransport transport = new SecureTransport(tls);
transport.initialize();
```

---

## Project Architecture

```
v2/
├── jrobotics-core         # Atomic Lifecycle, EventBus, RobotExecutors, Vector3, DH, i18n
├── jrobotics-hal          # GPIO, I2C, SPI, Serial, Pi4J & SimulatedHalProvider
├── jrobotics-sensor       # LiDAR, IMU, Ultrasonic, OpenCV, Vosk, Kalman/EKF/ParticleFilter
├── jrobotics-actuator     # Motors, Servos, ServoBank, Emergency Stop interlocks
├── jrobotics-processor    # PID, A*, DWA, RRT, SLAM, DJL, DQN, PPO, Behavior Trees, Swarm
├── jrobotics-simulation   # PhysicsWorld, Vector3Pool, Quadtree/Octree, 2D/3D Visualizers
├── jrobotics-network      # TCP/UDP JSON, TLS 1.3, PBKDF2/RBAC, Swarm DSM, OTA, Dashboard
├── jrobotics-robot        # DifferentialDrive, RoboticArm (CCD IK), Humanoid, HW Adapters
├── jrobotics-bridge       # ROS 2 (jros2client), MQTT (Paho), Cloud Digital Twin
├── jrobotics-benchmark    # JMH microbenchmark suites
├── jrobotics-demo         # Dashboard, 2D/Console, 3D (jME3), Digital Twin & Core demos
├── jrobotics-cli          # Picocli operator CLI
└── jrobotics-editor       # JavaFX visual robot designer
```

---

## Documentation

- [Architecture & Design Guide](ARCHITECTURE.md)
- [Networking & Security Specification](NETWORKING.md)
- [Development Roadmap & Milestones](ROADMAP.md)
- [Project Credits & Bibliography](CREDITS.md)
- [AI Agent & Contributor Guidelines](AGENTS.md)

---

## License

This project is licensed under the **MIT License**. See the [LICENSE](LICENSE) file for details.

## Authors & Maintainers

- **Silvère Martin-Michiellot** — *Lead Architect & Developer* — <silvere.martin@gmail.com>
- **Google DeepMind / Antigravity AI** — *Co-Developer & Security/QA Auditor*
