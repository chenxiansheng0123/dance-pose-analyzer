# Dance Pose Analyzer - Feature Roadmap

## Competitor Analysis: "舞动时光"

### Their Core Features (17 pages)

**Bottom Navigation (5 tabs):**
1. 📺 首页 - Video feed/library
2. ✂️ 剪辑 - Video editor
3. 🤖 分析 - AI pose analysis
4. 📈 统计 - Progress stats
5. 👤 我的 - User profile

**Additional Pages:**
- 💬 AI Dialog - Chat-based coaching
- 🎵 Beat Alignment - Music sync
- 💃 Dance Advice - Guidance system
- 📋 History - Past analyses
- ☁️ Cloud Sync - Multi-device
- 🔗 Share - Social features
- 👑 VIP - Premium subscription
- 💾 Storage Management

---

## Feature Comparison

| Feature | Us | Them | Notes |
|---------|-------|------|-------|
| **AI Pose Analysis** | ✅ | ✅ | Core feature parity |
| **Teacher-Student Comparison** | ✅ | ✅ | Same-frame dual ROI |
| **AI Text Report** | ✅ | ✅ | We use DeepSeek API |
| **Radar Chart Visualization** | ✅ | ❓ | **Likely our unique** |
| **Dark/Light Theme** | ✅ | ❓ | **Likely our unique** |
| **Fullscreen ROI Selector** | ✅ | ❓ | **Our unique UX** |
| | | | |
| **Video Editing** | ❌ | ✅ | Confirmed: `editor-page` with activity cards |
| **Beat Alignment** | ❌ | ✅ | Confirmed: `beat-alignment` page exists |
| **AI Chat Assistant** | ❌ | ✅ | Confirmed: `ai-dialog` with markdown, streaming text |
| **History / Progress** | ❌ | ✅ | Confirmed: `video-history` + `stats` pages |
| **Cloud Sync** | ❌ | ❓ | `sync-list` page exists, unclear if functional |
| **Stats Dashboard** | ❌ | ✅ | Confirmed: trend charts, pie illustration |
| **Social Sharing** | ❌ | ✅ | Confirmed: `share` with poster generation |
| **VIP System** | ❌ | ❓ | `vip` page exists, no payment confirmation |

**Note:** Competitor features marked ✅ are verified from page directory + CSS class names. ❓ means inferred but not confirmed.

---

## Prioritized Feature Backlog

### 🔥 Phase 1: Quick Wins (1 week)
Boost competitiveness with minimal backend dependencies.

#### 1. History / Recent Analyses (1 day)
**Value:** Let users revisit past reports without re-analyzing.

**Implementation:**
- Store analysis results in Room database (SQLite)
- Schema: `Analysis(id, timestamp, videoUri, teacherRoi, studentRoi, score, duoAnalysisJson)`
- Add "历史" tab to MainActivity RecyclerView
- Tap an item → restore cached `DuoAnalysis` → open `ReportActivity`
- Optional: Thumbnail generation with `MediaMetadataRetriever.getFrameAtTime()`

**Files:**
- `app/src/main/java/com/dancetime/app/db/AnalysisEntity.java` (new)
- `app/src/main/java/com/dancetime/app/db/AnalysisDao.java` (new)
- `app/src/main/java/com/dancetime/app/db/AppDatabase.java` (new)
- `MainActivity.java` - add history tab

**Dependencies:**
```gradle
implementation "androidx.room:room-runtime:2.6.1"
annotationProcessor "androidx.room:room-compiler:2.6.1"
```

**Effort:** 1 day

---

#### 2. AI Chat Assistant (1 day)
**Value:** Let users ask follow-up questions about their report.

**Implementation:**
- Add a floating chat button on `ReportActivity`
- Opens a dialog with EditText + Send button
- Context: Send the AI summary + user question to DeepSeek API
- Display response in a simple message list (RecyclerView)
- Reuse existing `DeepSeekClient` with a new prompt template

**Prompt Template:**
```
你是舞蹈教练，刚刚给学生生成了这份分析报告：

{previous_summary}

学生现在提问：{user_question}

请用简洁友好的语气回答（2-3 句话）。
```

**Files:**
- `ReportActivity.java` - add FAB + dialog
- `DeepSeekClient.java` - add `chatWithContext(summary, question)` method

**Effort:** 1 day

---

#### 3. Progress Stats Dashboard (2 days)
**Value:** Motivate users with visual progress tracking.

**Implementation:**
- New `StatsActivity` accessible from MainActivity action bar
- Query Room database for all analyses, group by date
- Display:
  - **Line chart:** Score over time (use MPAndroidChart library)
  - **Summary cards:** Total sessions, average score, improvement trend
  - **Dimension breakdown:** Bar chart for 5D scores (framework, coordination, etc.)
  - **Recent sessions:** List last 5 analyses with dates

**Dependencies:**
```gradle
// In settings.gradle or build.gradle (project level)
dependencyResolutionManagement {
    repositories {
        maven { url 'https://jitpack.io' }
    }
}

// In app/build.gradle
implementation 'com.github.PhilJay:MPAndroidChart:v3.1.0'
```

**Files:**
- `StatsActivity.java` (new)
- `activity_stats.xml` (new)
- `AnalysisDao.java` - add aggregation queries

**Effort:** 2 days

---

### 📌 Phase 2: Dance-Specific Features (1 week)

#### 4. Beat Alignment Indicator (3-5 days)
**Value:** Show if the student is dancing on-beat.

**Implementation:**
- Extract audio from video with `MediaExtractor`
- Detect beats with onset detection (e.g., Aubio library via JNI, or FFT peak detection)
- Compare beat timestamps to movement peaks (velocity spikes in joint positions)
- Display rhythm score (0-100) on report
- Timeline visualization: beat markers vs movement markers

**Challenges:**
- FFT / audio processing in Android (can offload to Python script via `ProcessBuilder`)
- Or use a cloud beat detection API (Spotify/Essentia)

**Files:**
- `BeatDetector.java` (new)
- `DuoAnalysis.java` - add `rhythmScore` field
- `ReportActivity.java` - display rhythm card

**Effort:** 3-5 days (depends on audio processing complexity)

---

#### 5. Lightweight Video Trimming (5 days)
**Value:** Let users crop videos before analysis to focus on specific segments.

**Implementation:**
- Add a "裁剪视频" button before ROI selection
- Use `MediaCodec` + `MediaMuxer` to re-encode a segment (Android native, no FFmpeg)
- UI: Two-handle seekbar to select start/end time
- Save trimmed video to cache, pass to analysis pipeline

**Alternative:** Use FFmpeg-kit library for simpler API.

**Files:**
- `VideoTrimActivity.java` (new)
- `activity_video_trim.xml` (new)
- `VideoTrimmer.java` - MediaCodec wrapper

**Effort:** 5 days

---

### 💡 Phase 3: Long-Term Enhancements (3+ weeks)

#### 6. Cloud Sync (2 weeks)
- Backend: Firebase Firestore or custom REST API
- Sync analysis history across devices
- User authentication (Google Sign-In)

#### 7. Social Sharing (2 weeks)
- Share report cards as images (canvas rendering)
- Share to WeChat, Douyin, etc. via Android Share Sheet
- Optional: In-app feed of shared analyses (backend required)

#### 8. VIP / Monetization (1 week)
- Google Play Billing integration
- Free: 5 analyses/month
- Premium: Unlimited + cloud storage + ad-free

---

## Immediate Next Steps

**Start with Phase 1 (Quick Wins):**

1. **Today:** Implement History (Room database + UI)
2. **Tomorrow:** Add AI Chat Assistant (dialog + DeepSeek API)
3. **Next 2 days:** Build Stats Dashboard (charts + aggregation)

After Phase 1 is live, re-evaluate user feedback before committing to Phase 2.

---

## Notes

- **Our current strengths:** Cleaner UX (direct-to-report flow), unique radar chart, fullscreen ROI selector, dual themes
- **Their strengths:** Richer feature set (editing, history, stats, chat), established user base
- **Strategy:** Focus on quick wins (history, chat, stats) to close the feature gap, then differentiate with better AI quality and UX polish.
