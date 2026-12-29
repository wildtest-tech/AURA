# Mobile Jarvis (AURA) — Product Specification & Architecture

> **Scope & Philosophy:** Designed to be realistic for a **solo developer or small team (1–3 people)**. Everything in the MVP is achievable with today's Android and iOS APIs—explicitly noting platform restrictions (especially iOS sandboxing) so you don't waste weeks chasing impossible OS features.

---

## 1. Core Concept

### What the App Is
**AURA** (your mobile Jarvis) is a voice-first, context-aware personal AI assistant for Android and iOS that acts as a **calm, intelligent co-pilot** rather than a passive chatbot. Instead of forcing you to bounce between apps for calendars, reminders, messages, research, and smart home controls, it gives you a single conversational interface backed by long-term personal memory and tool execution.

### Main Purpose
- **Reduce cognitive friction:** Capture thoughts, manage schedules, and execute common mobile actions in one natural sentence.
- **Remember what matters:** Maintain structured memory of your preferences, routines, contacts, and ongoing projects so you never repeat yourself.
- **Act proactively (without being noisy):** Surface timely briefings, conflict alerts, and contextual nudges when they actually save you time.

### How It Should Feel
| Dimension | Feel |
|---|---|
| **Personality** | Composed, sharp, loyal, quietly witty — a British-butler-meets-chief-of-staff energy. |
| **Tone of Voice** | Warm, concise, unflappable, never overly enthusiastic or robotic. |
| **Interaction Style** | Speak-first, glanceable-second. Responses are short by default for voice, with rich visual cards when structured data helps. |
| **Aesthetic** | Dark, translucent holographic minimalism — deep obsidian canvas, electric cyan/blue reactive core, crisp sans-serif typography, subtle haptic pulses. |

---

## 2. How Jarvis Works (System Architecture)

```mermaid
flowchart TD
    subgraph Client ["Mobile App (iOS / Android)"]
        UI["Holographic Core UI & Action Cards"]
        Audio["Mic / VAD / Audio Player"]
        Local["On-Device Layer (Cache, Local DB, OS Bridges)"]
    end

    subgraph Backend ["Orchestration Backend"]
        GW["API Gateway & Auth (WebSocket / SSE)"]
        Router["Intent Router & Agent Orchestrator"]
        Mem["Memory Service (Vector + Structured DB)"]
        Tools["Tool Execution Layer"]
        Proactive["Scheduler & Proactive Engine"]
    end

    subgraph Providers ["External AI & Services"]
        STT["STT (Streaming Speech-to-Text)"]
        LLM["LLM (Reasoning + Function Calling)"]
        TTS["TTS (Low-Latency Streaming Voice)"]
        Ext["Calendar / Maps / Smart Home / Search APIs"]
    end

    Audio <--> GW
    UI <--> GW
    UI <--> Local
    GW --> STT
    STT --> Router
    Router <--> Mem
    Router <--> LLM
    Router --> Tools
    Tools <--> Ext
    Tools <--> Local
    LLM --> TTS
    TTS --> GW
    Proactive --> Router
```

### 2.1 Processing User Input (Voice + Text)
1. **Voice Capture & VAD:** On-device Voice Activity Detection (VAD) detects when you start and stop speaking, trimming silence before streaming audio chunks over WebSocket.
2. **Streaming STT:** Audio is transcribed in real time with partial transcripts shown on screen for instant visual feedback (target: `< 300 ms` partial text).
3. **Barge-In Support:** If the user speaks while Jarvis is talking, playback ducks/stops immediately and the pipeline pivots to the new utterance.
4. **Unified Text Path:** Text input bypasses STT and feeds directly into the same Orchestrator payload, tagged with `input_mode: "text"` (so responses can be slightly richer visually and skip TTS unless toggled on).

### 2.2 Context & Memory System
Jarvis uses a **three-tier memory model** so it stays fast, accurate, and affordable:

| Tier | What It Stores | Storage | Retention |
|---|---|---|---|
| **Working Memory** | Last 10–20 turns of the active session, current screen/location context, local time, pending confirmations. | Redis / in-memory session state | Current session (TTL ~2 hrs) |
| **Episodic Memory** | Summarized past conversations, completed tasks, decisions ("You decided to fly out Thursday morning"). | PostgreSQL + `pgvector` embeddings | Long-term, searchable by semantic similarity |
| **Semantic / Profile Memory** | Structured facts & preferences (name, home/work location, preferred wake time, VIP contacts, tone preference, smart home aliases). | PostgreSQL JSONB / key-value table | Persistent, user-editable & deletable |

**How retrieval works per turn:**
1. Pull profile facts (small, always injected in system prompt).
2. Run a fast hybrid lookup (vector + recency) over episodic memory for top 3–5 relevant snippets.
3. Run a background async **Memory Extractor** after each conversation turn to extract new facts/preferences without slowing down the live reply.

### 2.3 Action Decision & Tool Execution (Agent Loop)
1. **LLM Function Calling:** The orchestrator provides the LLM with a scoped set of typed tool schemas (e.g., `create_reminder`, `get_calendar_events`, `send_message`, `control_device`, `web_search`).
2. **Permission & Risk Tiers:**
   - **Auto-Execute (Low Risk):** Reading weather, answering questions, checking calendar, setting a timer, toggling a light.
   - **Confirm-First (Medium/High Risk):** Sending SMS/email, placing a call, deleting calendar events, locking/unlocking doors. The app renders a visual confirmation card and asks verbally (*"Ready to text Alex: 'Running 10 minutes late.' Shall I send it?"*).
3. **Structured Response Object:** Every tool returns compact JSON back to the LLM, which summarizes the outcome naturally.

### 2.4 Generating Responses (Voice + Visual)
- **Dual-Channel Output:** The backend streams two synchronized signals over the socket:
  1. **Spoken Text → Streaming TTS:** Short, conversational phrasing optimized for the ear (no markdown bullets, no raw URLs).
  2. **UI Card Payload (JSON):** Structured component data rendered simultaneously on screen (e.g., weather card, confirmation sheet, calendar agenda list, citation chips).
- **Low-Latency Target:** Aim for `< 1.2–1.8 s` time-to-first-audio (TTFA) using streaming STT → fast LLM → streaming TTS.

---

## 3. Key Functions & Capabilities

Honest mobile feasibility is critical—below is how each capability maps to **Android vs iOS reality**.

| Capability | MVP? | Android Feasibility | iOS Feasibility | How to Implement Realistically |
|---|---|---|---|---|
| **Natural voice conversation** | ✅ MVP | Full | Full | Streaming WebSocket audio pipeline + barge-in. |
| **Q&A & live web info** | ✅ MVP | Full | Full | LLM + web search tool (Tavily/Brave/Serper) with source cards. |
| **Reminders, alarms & schedule** | ✅ MVP | Full (native + cloud) | Full (EventKit + local notifications) | Start with in-app/local notifications + Google/Apple Calendar sync. |
| **Personal memory** | ✅ MVP | Full | Full | Profile + vector memory with a user-visible "What Jarvis Knows" editor. |
| **Calls & messages on command** | ✅ MVP (assisted) | High (can open/pre-fill; direct call/SMS needs special permissions & Play policy review) | Medium (cannot silently send SMS or place calls without user tap) | Use deep links / native compose sheets + `tel:` URI with a one-tap or Siri Shortcuts handoff. |
| **Smart home control** | Phase 2 | High | High | Integrate via **Home Assistant** REST/WebSocket API or cloud APIs (Hue, Google Home, Matter bridges). |
| **Notification reading & summary** | Phase 2 | High (`NotificationListenerService` with user opt-in) | **Very Limited** (iOS blocks third-party apps from reading other apps' notifications) | On Android: local listener + on-device summarization. On iOS: pull from **authorized cloud integrations** (Gmail, Slack, Calendar) instead. |
| **Proactive suggestions** | Phase 2 | Full | Full (via push notifications) | Cron/event-driven backend jobs: morning briefing, departure alerts, meeting prep, conflict warnings. |
| **Quick capture & voice notes** | ✅ MVP | Full | Full | Instant transcript → tagged note/task in personal memory. |
| **App Shortcuts / Widgets** | ✅ MVP | Full (Quick Settings tile, home widget) | Full (Lock Screen widget, Action Button, Siri Shortcuts) | Essential workaround for hands-free activation on iOS. |
| **Multimodal camera vision** | Phase 3 | Full | Full | Snap/point camera to read documents, identify parts, or summarize whiteboards. |

> [!WARNING]
> **Platform Reality Check:** Third-party iOS apps **cannot** run an always-on custom wake word ("Hey Jarvis") in the background like Siri, nor can they read system-wide notifications from other apps. Design your UX around Lock Screen widgets, the iPhone Action Button, and Siri Shortcuts ("Ask AURA") on iOS, while offering an optional foreground/background wake-word mode on Android.

---

## 4. User Experience Flow

### 4.1 Starting a Conversation
- **Primary (Instant):** Tap the central glowing core on the Home screen, or hold the Lock Screen widget / iPhone Action Button.
- **Hands-Free (Android / Foreground):** Optional on-device wake word (e.g., Picovoice Porcupine) when the app is open or running in an opt-in Android foreground service.
- **Text Mode:** Tap the keyboard icon or swipe up on the bottom pill to type silently (e.g., in a meeting).

### 4.2 Main Screens (4 Core Views)
1. **Core / Live Assistant Screen (Home):**
   - Full-screen dark obsidian backdrop.
   - Centerpiece: animated holographic orb/avatar (can incorporate your generated holographic portrait as an optional avatar mode alongside the minimal orb).
   - Floating contextual card slot above the bottom controls (shows active timer, next meeting, confirmation prompt, or answer summary).
   - Bottom dock: Mic button, Keyboard toggle, Camera (Phase 3), Settings.
2. **Briefing / Timeline Screen:**
   - Daily morning summary, upcoming calendar items, reminders, and proactive nudges in one scrollable feed.
3. **Memory & Persona Screen ("What Jarvis Knows"):**
   - View, edit, pin, or delete stored facts/preferences.
   - Controls for voice selection, response verbosity (Brief / Balanced / Detailed), and humor level.
4. **History & Connections Screen:**
   - Searchable conversation log.
   - OAuth toggles for Calendar, Gmail, Contacts, Smart Home (Home Assistant), and OS permissions.

### 4.3 Voice Activation & Visual Feedback States
Every state has a distinct **visual, motion, and haptic** signature so the user knows what Jarvis is doing without reading text:

| State | Visual Core Behavior | Color / Motion | Haptic / Audio Cue |
|---|---|---|---|
| **Idle** | Soft, slow breathing ring | Deep cyan, low opacity, 4s pulse | None |
| **Listening** | Reactive radial waveform synced to mic amplitude | Bright electric blue, dynamic ripples | Light tap on start |
| **Thinking / Acting** | Rotating segmented arc / orbital circuit rings | Cyan + subtle white shimmer, faster spin | Subtle tick when tool runs |
| **Speaking** | Smooth fluid wave synced to TTS output volume | Warm-white core inside cyan glow | None |
| **Needs Confirmation** | Core dims slightly; crisp action card slides up | Amber accent border on confirm button | Double soft tap |
| **Offline / Error** | Core turns muted slate with dashed ring | Muted gray/amber | Soft low chime |

---

## 5. Technical Recommendations

### 5.1 Suggested Tech Stack (Solo-Dev Optimized)

| Layer | Recommended Choice | Why |
|---|---|---|
| **Mobile Frontend** | **React Native (Expo)** or **Flutter** | Single codebase for iOS & Android, mature audio/WebSocket/widget support, fast iteration. (Use Expo Dev Builds for native audio/VAD modules.) |
| **Voice Activation / VAD** | **Silero VAD** (on-device) + optional **Porcupine** (wake word) | Low battery/CPU; avoids streaming silence to the cloud. |
| **Backend API** | **Python (FastAPI)** or **TypeScript (Node/Hono)** | FastAPI shines for AI orchestration & async WebSockets; TypeScript lets you share types with React Native. |
| **Database & Memory** | **Supabase (PostgreSQL + `pgvector`)** + **Redis** | Auth, relational tables, vector search, and realtime in one managed service—minimal DevOps for a solo dev. |
| **STT (Speech-to-Text)** | **Deepgram Nova-2/3** (streaming) | Extremely fast, accurate, great endpointing, reasonable cost. |
| **LLM (Reasoning)** | **Gemini 2.5 Flash** / **GPT-4o-mini** for fast routing + **larger model** only for complex reasoning | Model routing keeps median latency under ~1s and slashes API cost. |
| **TTS (Voice Output)** | **ElevenLabs Flash** or **Cartesia Sonic** (streaming) | Natural British/composed voice options with sub-300ms streaming latency. |
| **Alternative (Phase 2)** | **Realtime Speech-to-Speech API** (e.g., Gemini Live / OpenAI Realtime) | Ultra-natural prosody and barge-in, though higher per-minute cost and slightly tighter tool-control patterns. |
| **Push & Scheduling** | **Expo Push / FCM / APNs** + **Cron / Upstash QStash** | Reliable proactive briefings and reminders without managing heavy worker clusters. |
| **Smart Home (Phase 2)** | **Home Assistant API** | Single bridge gives you lights, plugs, locks, thermostats, and Matter devices without maintaining 10 vendor SDKs. |

### 5.2 Offline vs Online Capabilities

| Scenario | What Still Works | How |
|---|---|---|
| **Full Connectivity (Online)** | Everything: streaming voice, live search, complex reasoning, cloud memory, smart home. | Full cloud orchestration pipeline. |
| **Weak / Intermittent Network** | Cached briefing, queued text commands, local reminders/timers. | Optimistic UI + local retry queue (SQLite / WatermelonDB). |
| **Fully Offline** | Local alarms/timers, viewing today's synced agenda & saved memories, basic command parser (e.g., "set timer 5 min", "call Mom"). | On-device OS STT (`SFSpeechRecognizer` / Android `SpeechRecognizer`) + lightweight regex/intent router + local SQLite cache. |

### 5.3 Privacy & Data Handling
Trust is make-or-break for an always-personal assistant:
- **Zero-Retention Audio Policy:** Stream audio to STT, transcribe, and immediately discard raw audio buffers—never store raw voice recordings unless the user explicitly enables voice notes.
- **Data Minimization:** Only send the minimal relevant memory snippets and tool outputs to the LLM provider. Use enterprise/API tiers that **do not train on user data**.
- **Encryption:** TLS 1.3 in transit; AES-256 at rest; store OAuth tokens and device credentials in OS **Keychain (iOS) / Keystore (Android)**.
- **Transparency & Control:**
  - Dedicated **"What Jarvis Knows"** screen with one-tap delete/edit.
  - One-tap **"Forget last 10 minutes"** / **Incognito Session** toggle.
  - Full **"Export my data"** and **"Delete account & all memory"** buttons (also required for App Store / Play Store compliance).
- **Clear Consent for High-Risk Actions:** Never send messages, make calls, or unlock doors without explicit user confirmation.

---

## 6. Personality & Response Style

### Voice Profile
- **Archetype:** Refined, loyal chief of staff—think calm precision, quiet warmth, and effortless competence.
- **Formality:** Polished-casual. Uses contractions naturally ("I'll", "It's"), avoids slang, emojis, and robotic filler ("Certainly! As an AI language model...").
- **Address Style:** Uses the user's name occasionally (not every sentence); optional light "Sir/Ma'am" or formal toggle in Settings—default off so it feels natural rather than gimmicky.

### Humor Level
- **Default:** Dry, understated wit **5–10% of the time**, mostly when things are low-stakes or the user jokes first.
- **Zero humor** during urgent, stressful, financial, medical, or scheduling-conflict situations.

### Response Length & Formatting Rules
| Context | Target Length | Style |
|---|---|---|
| **Quick action / confirmation** | 1 short sentence | *"Done. Reminder set for 8 AM tomorrow."* |
| **Factual / status question** | 1–2 sentences spoken + card | *"It's 14°C and overcast—you'll want a jacket if you're heading out after five."* |
| **Complex explanation** | 2–3 sentence spoken summary + structured card | Offer depth instead of dumping a wall of text: *"I've put the full breakdown on your screen."* |
| **Error / limitation** | Direct + alternative | *"I can't send iMessages directly from here, but I've drafted it for you—just tap send."* |

### Example Dialogues
> **User:** "What's my afternoon look like?"  
> **Jarvis:** "Clear until 2 PM, then your design review with Maya. I'd wrap up prep by 1:45—want a heads-up ten minutes before?"

> **User:** "Remind me to buy coffee when I get near the store tomorrow."  
> **Jarvis:** "Added to your reminders for tomorrow morning. Which shop should I anchor it to?"

> **User:** "Is it going to rain? I really don't want to carry an umbrella."  
> **Jarvis:** "Forty percent chance around 4 PM. Probably fine for a short walk—just optimistic enough to leave the umbrella and regret it slightly."

---

## 7. Phased Solo-Developer Roadmap

| Phase | Timeline | Goal & Deliverables |
|---|---|---|
| **Phase 1: MVP** | Weeks 1–6 | Expo/Flutter app + FastAPI backend, streaming voice loop (STT → LLM → TTS), holographic core states, basic calendar/reminders/web search tools, 3-tier memory + "What Jarvis Knows" editor, assisted calls/SMS deep links, Lock Screen widget / Action Button. |
| **Phase 2: Real Assistant** | Weeks 7–12 | Proactive morning briefings & smart alerts, Home Assistant smart home integration, Android notification summarization, iOS Gmail/Slack cloud summaries, offline fallback queue. |
| **Phase 3: Multimodal & Polish** | Months 4+ | Camera vision mode, custom wake word tuning (Android), realtime speech-to-speech upgrade, richer spatial/holographic avatar animations. |

### Open Product Decisions to Lock Before Coding
1. **App Name & Branding:** Stick with **AURA** (matching your repo) or something else? *(Avoid trademarked "Jarvis" for public App Store / Play Store listings.)*
2. **Mobile Framework:** React Native (Expo) vs Flutter—pick whichever you already ship fastest in.
3. **Voice Architecture for MVP:** Cascaded pipeline (Deepgram + Gemini/GPT + ElevenLabs/Cartesia) for lower cost & tighter tool control vs Realtime Speech-to-Speech API for ultra-natural conversation.
4. **Target Platform First:** Build iOS + Android in parallel via cross-platform, or dogfood on your own phone's OS first?
