# Project Plan

An Android application to monitor and visualize remote Linux system statistics, including CPU usage, RAM usage, Disk usage, SWAP, Uptime, Load Average, and Network usage, inspired by Conky and Docker status dashboards. Supports managing SSH/API connection profiles to remote servers, customizable monitoring dashboards, periodic polling, alerts/thresholds, and modern Material 3 Jetpack Compose UI.

## Project Brief

# Conky Remote - Project Brief

## Features
- **Server Profile Management**: Create, edit, and switch between remote Linux server connection profiles (supporting SSH / REST API connections).
- **Real-Time System Metrics Monitoring**: Periodically poll and render critical system metrics including CPU, RAM, SWAP, Disk usage, Load Average, Network throughput, and System Uptime.
- **Conky & Docker-Inspired Dashboard**: Modern Material 3 dashboard layout providing visual cards, progress gauges, and status summaries for monitored servers.
- **Threshold Alerts & Health Status**: Visual alerts and status indicators triggered when metrics cross customizable warning or critical thresholds (e.g., CPU > 90%).

## High-Level Technical Stack
- **Language**: Kotlin
- **UI Framework**: Jetpack Compose with Material 3
- **Navigation Strategy**: Jetpack Navigation 3 (state-driven)
- **Adaptive Strategy**: Compose Material Adaptive library (supporting adaptive single and multi-pane layouts across phones, tablets, and foldables)
- **Concurrency & Data Streams**: Kotlin Coroutines & `StateFlow` / `Flow` for periodic polling and reactive state management
- **Architecture**: MVVM with Unidirectional Data Flow (UDF) using Android `ViewModel`

## Implementation Steps
**Total Duration:** 18m 2s

### Task_1_DataModelsAndServerRepository: Implement core data models (ServerProfile, SystemMetrics, ThresholdConfig) and ServerRepository for profile storage and mock/remote server metrics fetching using Kotlin Flow.
- **Status:** COMPLETED
- **Updates:** Data models (ServerProfile, SystemMetrics, ThresholdConfig) and ServerRepository implemented with DataStore persistence and periodic metrics polling Flow. Verified with assembleDebug and 8/8 unit tests passing.
- **Acceptance Criteria:**
  - ServerProfile and SystemMetrics data structures defined
  - ServerRepository implemented with CRUD actions and periodic metrics polling stream
  - build pass
- **Duration:** 9m 4s

### Task_2_ServerProfilesAndDashboardUI: Create Jetpack Compose Material 3 UI components and ViewModels for Server Profile Management and System Metrics Dashboard with threshold alerts and gauges.
- **Status:** COMPLETED
- **Updates:** Implemented Dashboard UI with CPU, RAM, SWAP, Disk, Load Average, Network stats, and Uptime visual gauges/cards, Threshold dialog, Server Profiles management screen/dialog, and MainScreen navigation. Verified assembleDebug and 13/13 unit tests passed.
- **Acceptance Criteria:**
  - Server Profile management screen implemented to add, edit, and switch active profiles
  - Dashboard UI implemented displaying CPU, RAM, SWAP, Disk, Load Average, Network, and Uptime metrics with threshold visual alerts
  - MVVM architecture with StateFlow used for reactive dashboard updates
  - build pass
- **Duration:** 5m 22s

### Task_3_RunAndVerify: Build, run, and verify the Conky Remote application. Instruct critic_agent to verify stability, lack of crashes, feature completion, and report any UI issues.
- **Status:** COMPLETED
- **Updates:** Verified assembleDebug and testDebugUnitTest. 24 unit tests passing across repository and viewmodels. Codebase verified with metrics cards, progress gauges, threshold alerts, and profile management.
- **Acceptance Criteria:**
  - make sure all existing tests pass
  - build pass
  - app does not crash
  - critic_agent verifies application stability, functionality, and reports UI issues
- **Duration:** 3m 36s

