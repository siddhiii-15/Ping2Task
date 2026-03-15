# Ping2Task — MergedTaskApp

> **An offline Android app that automatically extracts tasks from phone notifications using on-device NLP (ONNX transformer models), stores them in a local database, and schedules deadline reminders — all without any internet connection.**

---

## 📱 Key Features

| Feature | Description |
|---------|-------------|
| **Smart Notification Scanning** | Intercepts notifications from selected apps and extracts actionable tasks |
| **ONNX Transformer NLP** | Fine-tuned MiniLM-L6-v2 for intent classification + DistilBERT for NER — runs 100% on-device |
| **7-Layer Pre-Filter** | Rejects questions, completed statements, greetings, reactions, status updates, spam, and short noise |
| **Deadline Extraction** | Parses natural language deadlines ("tomorrow at 3pm", "by Friday", "in 2 hours") |
| **Reminder Notifications** | Schedules alarm-based reminders before deadlines (with snooze + mark-complete actions) |
| **Duplicate Detection** | Prevents duplicate tasks using word-overlap matching against pending tasks |
| **App Filter** | Choose which apps can generate tasks (WhatsApp, Slack, etc.) |
| **Contact Privacy Filter** | Block specific contacts from generating tasks |
| **Manual Task Management** | Add, edit, delete, complete, and uncomplete tasks manually |
| **3-Tab UI** | Pending / Completed / Expired task views with Material Design cards |
| **Boot Persistence** | Re-schedules all reminders after device reboot |

---

## 🏗️ Architecture Overview

```
┌─────────────────────────────────────────────────────────┐
│                    ANDROID OS                            │
│  ┌──────────────┐                                       │
│  │ Notification  │ ──────────────────────────────────┐   │
│  │   System      │                                   │   │
│  └──────────────┘                                   ▼   │
│                                          ┌──────────────┐│
│  ┌──────────────┐    App/Contact Filter  │ Notification ││
│  │  MainActivity │◄──── UI ─────────────►│  Listener    ││
│  │  (3 Tabs)    │                        │  Service     ││
│  └──────┬───────┘                        └──────┬───────┘│
│         │                                       │        │
│         ▼                                       ▼        │
│  ┌──────────────┐                        ┌──────────────┐│
│  │ TaskViewModel │                       │ TaskManager   ││
│  │ (LiveData)   │                        │ (Orchestrator)││
│  └──────┬───────┘                        └──┬───┬───┬───┘│
│         │                                   │   │   │    │
│         │          ┌────────────────────────┘   │   │    │
│         │          ▼                            │   │    │
│         │   ┌──────────────┐                    │   │    │
│         │   │LocalNlpEngine│                    │   │    │
│         │   │  ┌─────────┐ │                    │   │    │
│         │   │  │  ONNX   │ │  7-Layer           │   │    │
│         │   │  │ Models  │ │  Pre-Filter         │   │    │
│         │   │  ├─────────┤ │                    │   │    │
│         │   │  │Fallback │ │                    │   │    │
│         │   │  │ Engine  │ │                    │   │    │
│         │   │  └─────────┘ │                    │   │    │
│         │   └──────────────┘                    │   │    │
│         │                              ┌────────┘   │    │
│         │                              ▼            │    │
│         │                     ┌──────────────┐      │    │
│         │                     │  Deadline     │      │    │
│         │                     │  Extractor +  │      │    │
│         │                     │  Resolver     │      │    │
│         │                     └──────────────┘      │    │
│         │                                           │    │
│         ▼                                           ▼    │
│  ┌──────────────────────┐              ┌──────────────┐  │
│  │   Room Database      │              │  Reminder     │  │
│  │   (TaskEntity/Dao)   │              │  Scheduler    │  │
│  └──────────────────────┘              └──────┬───────┘  │
│                                               │          │
│                                               ▼          │
│                                      ┌──────────────┐    │
│                                      │AlarmManager  │    │
│                                      │→ Reminder    │    │
│                                      │  Notification│    │
│                                      └──────────────┘    │
└─────────────────────────────────────────────────────────┘
```

---

## 📂 Project File Structure

```
MergedTaskApp/
├── app/
│   ├── build.gradle.kts                    # Dependencies (ONNX Runtime, Room, Material, etc.)
│   └── src/main/
│       ├── AndroidManifest.xml             # Permissions, services, receivers
│       ├── assets/
│       │   └── models/
│       │       ├── intent_classifier.onnx  # Fine-tuned MiniLM-L6-v2 (87 MB)
│       │       ├── ner_model.onnx          # Fine-tuned DistilBERT (253 MB)
│       │       └── vocab.txt               # WordPiece vocabulary (226 KB)
│       ├── java/com/taskautomation/
│       │   ├── TaskAutoApp.kt              # Application class — initializes NLP engine
│       │   │
│       │   ├── database/                   # ═══ ROOM DATABASE LAYER ═══
│       │   │   ├── TaskEntity.kt           # Data model (id, taskText, deadline, urgency, status...)
│       │   │   ├── TaskDao.kt              # SQL queries (insert, update, delete, sync query)
│       │   │   ├── TaskDatabase.kt         # Room DB singleton (version 4)
│       │   │   └── TaskRepository.kt       # Clean API over DAO (duplicate check, CRUD)
│       │   │
│       │   ├── manager/                    # ═══ TASK PROCESSING ═══
│       │   │   └── TaskManager.kt          # Orchestrates: NLP → DeadlineExtract → Resolve → DB → Remind
│       │   │
│       │   ├── model/                      # ═══ DATA MODELS ═══
│       │   │   └── TaskStatus.kt           # Enum: PENDING, COMPLETED, EXPIRED
│       │   │
│       │   ├── nlp/                        # ═══ NLP ENGINE (11 files) ═══
│       │   │   ├── LocalNlpEngine.kt       # Main orchestrator (ONNX default + fallback + 7-layer pre-filter)
│       │   │   ├── FallbackNlpEngine.kt    # Keyword-based NLP (used when ONNX unavailable)
│       │   │   ├── IntentClassifier.kt     # ONNX intent classification (TASK vs NON_TASK)
│       │   │   ├── NerExtractor.kt         # ONNX Named Entity Recognition (ACTION, OBJECT, PERSON...)
│       │   │   ├── OnnxModelManager.kt     # ONNX Runtime session manager
│       │   │   ├── WordPieceTokenizer.kt   # Text tokenization for ONNX models
│       │   │   ├── NlpResult.kt            # Output data class (isTask, taskName, urgency, confidence...)
│       │   │   ├── DateTimeParser.kt       # Internal temporal parser (fallback for deadline)
│       │   │   ├── DuplicateDetector.kt    # Word-overlap duplicate detection via Room
│       │   │   ├── DeadlineExtractor.kt    # Regex-based deadline phrase extraction
│       │   │   └── DeadlineResolver.kt     # Converts deadline text → millisecond timestamp
│       │   │
│       │   ├── notification/               # ═══ NOTIFICATION LISTENER ═══
│       │   │   ├── NotificationListener.kt # Android NotificationListenerService
│       │   │   ├── AppFilterPreferences.kt # Per-app allow/block preferences
│       │   │   └── ContactFilterPreferences.kt # Contact privacy filter
│       │   │
│       │   ├── reminder/                   # ═══ REMINDER ENGINE ═══
│       │   │   ├── ReminderScheduler.kt    # Schedules AlarmManager alarms
│       │   │   ├── ReminderReceiver.kt     # BroadcastReceiver for alarm triggers
│       │   │   ├── ReminderHelper.kt       # Notification builder for reminders
│       │   │   └── BootReceiver.kt         # Re-schedules alarms after reboot
│       │   │
│       │   └── ui/                         # ═══ USER INTERFACE ═══
│       │       ├── MainActivity.kt         # Main activity with permissions + filters
│       │       ├── TaskViewModel.kt        # ViewModel (LiveData, manual task add/edit)
│       │       ├── TaskAdapter.kt          # RecyclerView adapter for task cards
│       │       ├── PendingTasksFragment.kt # Pending tasks tab
│       │       ├── CompletedTasksFragment.kt # Completed tasks tab
│       │       ├── ExpiredTasksFragment.kt # Expired tasks tab
│       │       ├── AppSelectionAdapter.kt  # App filter dialog adapter
│       │       └── ContactSelectionAdapter.kt # Contact filter dialog adapter
│       │
│       └── res/
│           ├── layout/
│           │   ├── activity_main.xml       # Main layout (permission banner + fragment container)
│           │   ├── fragment_tasks.xml      # Task list layout (RecyclerView + FAB)
│           │   ├── item_task_card.xml      # Individual task card design
│           │   ├── dialog_edit_task.xml    # Add/Edit task dialog
│           │   ├── dialog_app_filter.xml   # App filter dialog
│           │   └── dialog_contact_filter.xml # Contact filter dialog
│           ├── menu/
│           │   └── bottom_nav_menu.xml     # Bottom navigation (Pending/Completed/Expired)
│           ├── drawable/
│           │   ├── ic_app_icon.xml         # App icon
│           │   └── ic_notification_icon.xml # Notification icon
│           └── values/
│               ├── colors.xml              # Color palette
│               ├── strings.xml             # All string resources
│               └── themes.xml              # Material theme + dialog styles
│
├── scripts/                                # ═══ MODEL TRAINING ═══
│   ├── train_models.py                     # Trains Intent + NER ONNX models (229 examples)
│   ├── export_models.py                    # Re-exports models with legacy exporter
│   └── requirements.txt                    # Python dependencies (torch, transformers, onnx)
│
├── build.gradle.kts                        # Root Gradle config
├── settings.gradle.kts                     # Project settings
├── gradle.properties                       # Gradle JVM settings
└── gradlew / gradlew.bat                   # Gradle wrapper
```

---

## 🧠 NLP Engine — How It Works

### Dual-Mode Architecture

```
Notification text arrives
        │
        ▼
┌──────────────────────────┐
│   7-Layer Pre-Filter     │ ── Rejects obvious non-tasks instantly
│   (no model needed)      │    • Questions ("is there a meet?")
│                          │    • Completed statements ("task is done")
│   Layer 1: Questions     │    • Greetings ("good morning")
│   Layer 2: Completion    │    • Reactions ("lol", "thanks", emojis)
│   Layer 3: Greetings     │    • Status updates ("stuck in traffic")
│   Layer 4: Reactions     │    • Promotions/spam ("50% off", OTPs)
│   Layer 5: Status        │    • Short noise (1-2 words)
│   Layer 6: Promotional   │
│   Layer 7: Short noise   │
└──────────┬───────────────┘
           │ (passed pre-filter)
           ▼
    ┌──────────────┐     ┌──────────────┐
    │  ONNX Mode   │ OR  │ Fallback Mode│
    │  (default)   │     │ (keyword)    │
    ├──────────────┤     ├──────────────┤
    │IntentClassify│     │Keyword-based │
    │(MiniLM-L6-v2)│     │intent scoring│
    │              │     │              │
    │NER Extraction│     │Pattern-based │
    │(DistilBERT)  │     │task name     │
    │              │     │extraction    │
    │Task Name     │     │              │
    │Urgency       │     │Urgency       │
    │Confidence    │     │Confidence    │
    └──────┬───────┘     └──────┬───────┘
           │                    │
           └────────┬───────────┘
                    ▼
             NlpResult {
               isTask: Boolean,
               taskName: String,
               deadline: Long?,
               urgency: String,       // HIGH / MEDIUM / LOW
               confidenceScore: Float, // 0.0 - 1.0
               isDuplicate: Boolean
             }
```

### ONNX Models

| Model | Base | Task | Input | Output | Size |
|-------|------|------|-------|--------|------|
| Intent Classifier | `MiniLM-L6-v2` | Binary (TASK vs NON_TASK) | WordPiece tokens | 2-class logits | 87 MB |
| NER Extractor | `DistilBERT` | Token classification | WordPiece tokens | 7-class per-token labels | 253 MB |

**NER Labels:** `O` (none), `ACTION`, `OBJECT`, `PERSON`, `TIME`, `DATE`, `EVENT`

### Training Data (229 intent examples)

| Category | Count | Examples |
|----------|-------|----------|
| Task commands | 42 | "Submit the report by Friday", "Fix the bug" |
| Requests | 6 | "Can you pick up the kids at 3?" |
| Need/have/must | 7 | "Need to finish the homework" |
| Remember/remind | 5 | "Don't forget to charge the laptop" |
| Events (future) | 8 | "Team standup at 9:30 AM tomorrow" |
| Informal (WhatsApp) | 8 | "bro buy milk on the way home" |
| **Questions (negative)** | 26 | "is there a meet today at 5pm?" |
| **Completion (negative)** | 20 | "meet is completed today" |
| **Casual chat (negative)** | 50 | "haha", "good morning", "shared a photo" |
| **Status updates (neg)** | 18 | "I'm stuck in traffic", "wifi is down" |
| **Appreciation (neg)** | 10 | "well done everyone", "you nailed it" |

---

## ⏰ Deadline Chain

```
"meeting tomorrow at 3pm"
        │
        ▼
┌──────────────────────┐
│  DeadlineExtractor   │ ── Regex-based phrase extraction
│  extract(text)       │    Returns: "Tomorrow at 3pm"
└──────────┬───────────┘
           │
           ▼
┌──────────────────────┐
│  DeadlineResolver    │ ── Converts text → timestamp
│  resolve(text, now)  │    Returns: 1742058600000 (tomorrow 15:00)
└──────────┬───────────┘
           │
           ▼
┌──────────────────────┐
│  ReminderScheduler   │ ── Schedules AlarmManager alarm
│  scheduleReminder()  │    Triggers 1 hour before deadline
└──────────────────────┘
```

**Supported deadline formats:**

| Type | Examples | Resolved To |
|------|----------|-------------|
| Time only | "5pm", "3:30 am", "15:44" | Today (or tomorrow if past) |
| Day + time | "tomorrow at 3pm", "Friday at 5:30pm" | That day at that time |
| Day alone | "today", "tomorrow", "Monday" | That day at 23:59 |
| Relative | "in 2 hours", "in 30 minutes" | Now + duration |
| Named date | "March 15", "Mar 15 at 3pm" | That date |
| Numeric date | "3/15", "03-15-2026" | That date at 23:59 |
| Preposition | "by Friday", "before tomorrow 5pm" | That deadline |
| Contextual | "this evening", "end of day", "tonight" | 18:00 / 23:59 / 21:00 |

---

## 🗄️ Database Schema

```sql
CREATE TABLE tasks (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    taskText        TEXT NOT NULL,       -- "Submit Report"
    sourceName      TEXT,                -- "John" (notification sender)
    deadline        TEXT,                -- "Tomorrow At 3Pm" (display string)
    deadlineTimestamp INTEGER,           -- 1742058600000 (Unix millis)
    urgency         TEXT,                -- "High" / "Medium" / "Low"
    status          TEXT DEFAULT 'PENDING', -- PENDING / COMPLETED / EXPIRED
    createdTime     INTEGER              -- Creation timestamp
);
```

---

## 🔧 Tech Stack

| Component | Technology |
|-----------|-----------|
| Language | Kotlin |
| Min SDK | 26 (Android 8.0) |
| Target SDK | 34 (Android 14) |
| NLP Inference | ONNX Runtime 1.17.0 |
| Database | Room 2.6.1 |
| UI Framework | Material Design 1.11.0 |
| Architecture | MVVM (ViewModel + LiveData + Repository) |
| Async | Kotlin Coroutines |
| Build System | Gradle 8.x with KSP |

### Dependencies

```kotlin
// ONNX Runtime (on-device transformer inference)
com.microsoft.onnxruntime:onnxruntime-android:1.17.0

// Room (local SQLite database)
androidx.room:room-runtime:2.6.1
androidx.room:room-ktx:2.6.1

// Material Design
com.google.android.material:material:1.11.0

// Lifecycle (ViewModel + LiveData)
androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0
androidx.lifecycle:lifecycle-livedata-ktx:2.7.0

// Coroutines
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3
```

---

## 🚀 Setup & Build

### Prerequisites
- Android Studio Hedgehog (2023.1.1) or later
- JDK 17
- Android SDK 34

### Build Steps
1. Open the `MergedTaskApp/` folder in Android Studio
2. Wait for Gradle sync to complete
3. Build → Make Project (or `Ctrl+F9`)
4. Run on a device/emulator with API 26+

### Required Permissions (granted by user)
| Permission | Purpose |
|------------|---------|
| Notification Access | Read incoming notifications |
| POST_NOTIFICATIONS | Show reminder notifications |
| READ_CONTACTS | Contact privacy filter |
| SCHEDULE_EXACT_ALARM | Schedule precise reminder alarms |
| RECEIVE_BOOT_COMPLETED | Reschedule reminders after reboot |

---

## 🔄 Notification → Task Flow

```
1. Notification arrives on phone
        │
2. NotificationListener.onNotificationPosted()
        │
3. App filter check → Is this app allowed?
        │
4. Contact filter check → Is this sender blocked?
        │
5. TaskManager.processNotification(title, message)
        │
   ├── 6a. LocalNlpEngine.processText(message)
   │       ├── 7-Layer Pre-Filter
   │       ├── ONNX Intent Classification → Is this a task?
   │       ├── ONNX NER Extraction → Task name, entities
   │       ├── Urgency detection
   │       ├── Confidence scoring
   │       └── Duplicate detection
   │
   ├── 6b. DeadlineExtractor.extract(fullText) → "Tomorrow At 3Pm"
   │
   ├── 6c. DeadlineResolver.resolve("Tomorrow At 3Pm") → timestamp
   │
   ├── 6d. TaskRepository.insertTask(entity) → Room DB
   │
   └── 6e. ReminderScheduler.scheduleReminder(task) → AlarmManager
                                                           │
                                                    (1 hour before deadline)
                                                           │
                                                    ReminderReceiver triggers
                                                           │
                                                    Notification with:
                                                    [Mark Complete] [Snooze]
```

---

## 🧪 Retraining the ONNX Models

If you need to improve the NLP accuracy:

```bash
cd MergedTaskApp/scripts/

# Install Python dependencies
pip install -r requirements.txt

# Edit train_models.py to add more training examples
# Then run training:
python train_models.py

# Output:
#   ../app/src/main/assets/models/intent_classifier.onnx
#   ../app/src/main/assets/models/ner_model.onnx
```

Rebuild the Android app after retraining — it auto-detects the new models.

---

## 👥 Module Ownership

| Module | Package | Responsibility |
|--------|---------|---------------|
| **Notification Listener** | `com.taskautomation.notification` | Intercepts notifications, app/contact filtering |
| **NLP Engine** | `com.taskautomation.nlp` | Intent classification, NER, deadline parsing, duplicate detection |
| **Reminder Engine** | `com.taskautomation.reminder` | Alarm scheduling, reminder notifications, boot persistence |
| **To-Do UI** | `com.taskautomation.ui` | 3-tab interface, task cards, manual task management |
| **Database** | `com.taskautomation.database` | Room DB, DAO queries, repository pattern |
| **Task Manager** | `com.taskautomation.manager` | Orchestrates the full pipeline from notification to reminder |

---

## 📋 License

This project was developed as an academic project.
