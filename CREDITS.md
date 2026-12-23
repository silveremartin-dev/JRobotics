# Credits & Acknowledgments

## JRobotics v2 — General Purpose Robotics Platform

### Authors & Core Contributors

- **Silvère Martin-Michiellot** — *Lead Architect & Principal Developer*
  - Email: <silvere.martin@gmail.com>
  - System architecture, robotics kinematics, multi-module framework design, and core platform development.
- **Google DeepMind / Antigravity AI** — *AI Pair Programmer & Security/QA Auditor*
  - Full-codebase security auditing, concurrency & numerical hardening, test suite validation, and documentation alignment.

---

## License

JRobotics is open-source software licensed under the **MIT License**. See the [LICENSE](LICENSE) file for the full text.

---

## Third-Party Libraries & Dependencies

| Library | License | Primary Role / Usage in JRobotics |
|:---|:---|:---|
| **[Jackson](https://github.com/FasterXML/jackson)** | Apache 2.0 | Secure JSON serialization for network framing, DSM, OTA metadata, and RL models |
| **[SLF4J](https://www.slf4j.org/) & [Logback](https://logback.qos.ch/)** | MIT / EPL | High-performance structured logging |
| **[Deep Java Library (DJL)](https://djl.ai/)** | Apache 2.0 | PyTorch / ONNX deep learning inference |
| **[JavaCV](https://github.com/bytedeco/javacv) / [OpenCV](https://opencv.org/)** | Apache 2.0 | Real-time computer vision & camera frame capture |
| **[Vosk](https://alphacephei.com/vosk/)** | Apache 2.0 | Offline speech recognition & voice command processing |
| **[jMonkeyEngine (jME3)](https://jmonkeyengine.org/)** | BSD 3-Clause | 3D visual simulation rendering and graphics pipeline |
| **[JavaFX](https://openjfx.io/)** | GPL 2.0 with Classpath Exception | 2D simulation visualizer and visual robot editor (`jrobotics-editor`) |
| **[Pi4J](https://pi4j.com/)** | Apache 2.0 | Hardware Abstraction Layer for Raspberry Pi GPIO |
| **[jros2client](https://github.com/lambdaprime/jros2client)** | Apache 2.0 | Native Java ROS 2 DDS bridge |
| **[Eclipse Paho](https://www.eclipse.org/paho/)** | EPL 2.0 | MQTT messaging client for IoT gateways |
| **[Java-WebSocket](https://github.com/TooTallNate/Java-WebSocket)** | MIT | Real-time telemetry WebSocket server (`DashboardServer`) |
| **[Picocli](https://picocli.info/)** | Apache 2.0 | Command-line interface (`jrobotics-cli`) |
| **[JUnit 5](https://junit.org/junit5/), [Mockito](https://site.mockito.org/) & [Awaitility](http://www.awaitility.org/)** | EPL 2.0 / MIT / Apache 2.0 | Automated unit & integration testing |
| **[JMH](https://openjdk.org/projects/code-tools/jmh/)** | GPL 2.0 with Classpath Exception | Microbenchmark measurement harnesses |

---

## Scientific & Algorithmic References

1. **State Estimation & Sensor Fusion**:
   - Kalman, R. E. (1960). *A New Approach to Linear Filtering and Prediction Problems*. Journal of Basic Engineering.
   - Thrun, S., Burgard, W., & Fox, D. (2005). *Probabilistic Robotics*. MIT Press.
   - Mahony, R., Hamel, T., & Pflimlin, J. M. (2008). *Nonlinear Complementary Filters on the Special Orthogonal Group*. IEEE Transactions on Automatic Control.

2. **Autonomous Navigation & Path Planning**:
   - Hart, P. E., Nilsson, N. J., & Raphael, B. (1968). *A Formal Basis for the Heuristic Determination of Minimum Cost Paths*. IEEE Transactions on SSC.
   - Fox, D., Burgard, W., & Thrun, S. (1997). *The Dynamic Window Approach to Collision Avoidance*. IEEE Robotics & Automation Magazine.
   - LaValle, S. M. (1998). *Rapidly-Exploring Random Trees: A New Tool for Path Planning*. Technical Report, Iowa State University.

3. **Behavior Trees & Kinematics**:
   - Colledanchise, M., & Ögren, P. (2018). *Behavior Trees in Robotics and AI: An Introduction*. CRC Press.
   - Wang, L. C., & Chen, C. C. (1991). *A Combined Optimization Method for Solving the Inverse Kinematics Problem of Mechanical Manipulators*. IEEE Transactions on Robotics and Automation.

4. **Swarm Intelligence & Reinforcement Learning**:
   - Reynolds, C. W. (1987). *Flocks, Herds and Schools: A Distributed Behavioral Model*. ACM SIGGRAPH.
   - Mnih, V., et al. (2015). *Human-level control through deep reinforcement learning*. Nature.
   - Schulman, J., et al. (2017). *Proximal Policy Optimization Algorithms*. arXiv:1707.06347.
   - McMahan, B., et al. (2017). *Communication-Efficient Learning of Deep Networks from Decentralized Data*. AISTATS.

---

*Credits Document — JRobotics Framework (Updated: December 2026)*
