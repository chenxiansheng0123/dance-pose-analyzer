# Dance Pose Analyzer

AI-powered dance pose analysis Android app with teacher-student comparison, dual-theme UI and 5-dimension radar chart visualization.

## Features

### Core Analysis
- **Real-time Pose Extraction**: Uses MediaPipe Pose Landmarker to extract 33 body keypoints from video
- **Teacher-Student Comparison**: Frame-by-frame alignment and similarity scoring
- **Multi-dimension Scoring**: Framework, Core, Rhythm, Power, Coordination (0-100 scale)
- **Issue Detection**: Identifies specific problems with timestamps and practice suggestions

### AI Report Generation
- **DeepSeek API Integration**: Generates detailed natural language feedback
- **Local Fallback**: Basic report when network unavailable
- **Structured Output**: Summary, key points, dimensional analysis, issue details

### UI/UX
- **Dual Theme Support**: 
  - 🌙 **Dark Mode** (Neon Sports): Deep blue-black background with fluorescent cyan accents
  - ☀️ **Light Mode** (Clean Card): Soft gray-white with gentle shadows
- **Radar Chart Visualization**: Pentagon chart showing 5-dimension performance
- **Gradient Cards**: Score card, issue numbers, play buttons with purple-blue gradients
- **Priority Labels**: Pink gradient badges highlighting the most important issues
- **Theme Persistence**: Saves user preference via SharedPreferences

## Screenshots

### Dark Mode
<table>
  <tr>
    <td><img src="docs/screenshots/dark-top.png" width="250"/><br/>Score Card</td>
    <td><img src="docs/screenshots/dark-radar.png" width="250"/><br/>Radar Chart</td>
    <td><img src="docs/screenshots/dark-issues.png" width="250"/><br/>Issue Cards</td>
  </tr>
</table>

### Light Mode
<table>
  <tr>
    <td><img src="docs/screenshots/light-top.png" width="250"/><br/>Score Card</td>
    <td><img src="docs/screenshots/light-radar.png" width="250"/><br/>Radar Chart</td>
    <td><img src="docs/screenshots/light-issues.png" width="250"/><br/>Issue Cards</td>
  </tr>
</table>

## Architecture

```
┌─────────────────────────────────────────────────────┐
│                   MainActivity                       │
│  ┌────────────┐  ┌────────────┐  ┌────────────┐   │
│  │ Select     │  │ Select     │  │ Crop       │   │
│  │ Teacher    │→ │ Student    │→ │ Timeline   │   │
│  │ Video      │  │ Video      │  │            │   │
│  └────────────┘  └────────────┘  └────────────┘   │
└─────────────────────────────────────────────────────┘
              ↓
┌─────────────────────────────────────────────────────┐
│              PoseExtractor (Service)                 │
│  ┌──────────────────────────────────────────────┐  │
│  │  MediaPipe Pose Landmarker                   │  │
│  │  • Extract 33 keypoints per frame            │  │
│  │  • Normalize coordinates                      │  │
│  │  • Calculate joint angles                     │  │
│  └──────────────────────────────────────────────┘  │
│               ↓                                     │
│  ┌──────────────────────────────────────────────┐  │
│  │  DuoAnalysis (Scorer)                        │  │
│  │  • Frame alignment (DTW)                     │  │
│  │  • Similarity scoring (0-100)                │  │
│  │  • Dimension scoring (5 aspects)             │  │
│  │  • Issue detection (joint/timeline)          │  │
│  └──────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────┘
              ↓
┌─────────────────────────────────────────────────────┐
│                 ReportActivity                       │
│  ┌────────────┐              ┌─────────────────┐   │
│  │ DeepSeek   │──Success──→  │ AI Report       │   │
│  │ API Client │              │ • Summary       │   │
│  │            │──Failure──→  │ • Key Points    │   │
│  │            │              │ • Radar Chart   │   │
│  └────────────┘              │ • Issue Cards   │   │
│                              └─────────────────┘   │
└─────────────────────────────────────────────────────┘
```

## Project Structure

```
dance-app/
├── app/src/main/
│   ├── assets/
│   │   └── pose_landmarker.task      # MediaPipe model (5.6MB)
│   ├── java/com/dancetime/app/
│   │   ├── MainActivity.java          # Video selection & cropping
│   │   ├── pose/
│   │   │   ├── PoseExtractor.java     # MediaPipe wrapper service
│   │   │   ├── PoseFrame.java         # Single-person keypoints
│   │   │   ├── DuoFrame.java          # Teacher-student pair
│   │   │   └── JointAngle.java        # Angle calculation
│   │   ├── score/
│   │   │   ├── DanceScorer.java       # Frame alignment & scoring
│   │   │   ├── DuoAnalysis.java       # Multi-dimension analysis
│   │   │   └── DuoScoreResult.java    # Result container
│   │   ├── report/
│   │   │   ├── DeepSeekClient.java    # API client (Chat Completion)
│   │   │   ├── DanceReport.java       # Structured report model
│   │   │   └── ReportGenerator.java   # JSON parsing & fallback
│   │   └── ui/
│   │       ├── ReportActivity.java    # Report display
│   │       ├── RadarChartView.java    # Custom radar chart
│   │       └── ThemeManager.java      # Theme state & colors
│   └── res/
│       ├── layout/
│       │   ├── activity_main.xml
│       │   └── activity_report.xml
│       ├── values/
│       │   └── colors.xml             # Dual-theme color palette
│       └── menu/
│           └── menu_report.xml        # Theme toggle action
├── build.gradle
├── gradle.properties                  # API_KEY (not in git)
└── README.md
```

## Setup

### Prerequisites
- Android Studio Hedgehog or later
- Android SDK 24+ (target 34)
- Gradle 8.0+
- Java 17+

### Configuration

1. Clone the repository:
```bash
git clone https://github.com/chenxiansheng0123/dance-pose-analyzer.git
cd dance-pose-analyzer
```

2. Create `gradle.properties` in project root:
```properties
# DeepSeek API Configuration
API_KEY=sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
API_BASE_URL=https://api.deepseek.com
```

3. Sync Gradle and build:
```bash
./gradlew build
```

### Running

Connect an Android device or start an emulator, then:
```bash
./gradlew installDebug
```

Or use Android Studio's Run button.

## Usage

1. **Select Teacher Video**: Tap "师生对比" button, select reference video
2. **Select Student Video**: Choose the student's performance video
3. **Crop Timeline**: Drag handles to select the analysis segment (max 10s)
4. **Wait for Analysis**: Pose extraction takes ~30-50 seconds
5. **View Report**: Tap "生成分析报告" to get AI feedback
6. **Toggle Theme**: Use the menu (⋮) in report page to switch Dark/Light mode

## Key Technologies

- **MediaPipe Pose Landmarker**: 33-point body tracking (BlazePose model)
- **Dynamic Time Warping (DTW)**: Frame alignment for different video speeds
- **DeepSeek R1 API**: Natural language report generation
- **Material Design 3**: CardView, gradients, theme system
- **Custom Canvas Drawing**: Radar chart with dynamic coloring

## Scoring Algorithm

### Frame Similarity (0-100)
- Computes weighted Euclidean distance of normalized keypoints
- Weights: arms (1.5×), legs (1.2×), torso (1.0×)
- Applies sigmoid transform: `100 / (1 + exp(k × (distance - threshold)))`

### 5-Dimension Scoring
1. **Framework** (架型): Upper body posture, shoulder-hip alignment
2. **Core** (核心): Torso stability, hip-spine coordination
3. **Rhythm** (节奏): Temporal consistency via velocity correlation
4. **Power** (力量): Joint angle range and variance
5. **Coordination** (协调性): Multi-joint symmetry and synchronization

### Issue Detection
- **Joint Issues**: Per-joint distance > 0.15 (normalized)
- **Timeline Issues**: Frame score < 60, grouped into continuous segments
- Prioritizes by: duration × severity × joint importance

## Development Notes

### Theme Implementation
- `ThemeManager.java`: Centralized color and state management
- `colors.xml`: Dual palette (dark_*, light_* prefixes)
- `styleCard()`: Applies border (dark) or shadow (light) based on theme
- `recreate()`: Rebuilds Activity when theme toggles

### Radar Chart Rendering
- Pentagon with 5 vertices (framework, core, rhythm, power, coordination)
- Draws guide circles, axes, labels, and filled data polygon
- Adapts colors for dark (cyan accent) and light (blue accent) themes

### API Integration
- `DeepSeekClient.java`: POST to `/chat/completions` with structured prompt
- JSON schema enforcement via system message
- 15s timeout with fallback to `ReportGenerator.generateFallback()`

## Future Enhancements

- [ ] Real-time camera comparison mode
- [ ] Historical report archive
- [ ] Export report as PDF/image
- [ ] Multi-angle video fusion
- [ ] Social sharing features
- [ ] Instructor feedback loop

## License

MIT License - feel free to use this project for learning and development.

## Credits

- **MediaPipe**: Google's open-source ML framework
- **DeepSeek**: AI report generation API
- **Material Design**: Google's UI design system

---

**Repository**: https://github.com/chenxiansheng0123/dance-pose-analyzer  
**Author**: chenxiansheng0123  
**Last Updated**: 2026-11-29
