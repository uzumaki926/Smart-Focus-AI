# Privacy Policy — Smart Focus AI / स्मार्ट फोकस एआई

**Last updated / अंतिम अपडेट: 8 December 2026**

---

## English

Smart Focus AI ("the app") is a focus / app-blocking and AI-tutor Android app. This policy explains what data it accesses, where it stays, and what leaves your device.

### 1. Data that stays on your device only

The app does **not** operate any server of its own and does **not** collect, sell, or transmit analytics or telemetry to the app developer. The following data is stored only in local app storage on your phone:

- **Focus session state and statistics** (session timers, today's focus minutes, session counts, local session logs).
- **Routine tasks and the daily reminder schedule** (task titles, times, reminder hour/minute).
- **Allowed-app slots** (package names of apps you allow during focus).
- **Usage screen-time reports** (aggregated foreground time per app), only after you grant the *Usage Access* permission. These reports are pruned after 90 days.
- **AI Tutor settings**: AI provider API keys, model IDs, custom endpoint URL, Tavily key, and your chat history. These are stored in the app's private SharedPreferences (`smart_focus_ai_tutor`).

### 2. Data that leaves your device (only when you use a feature)

- **AI Tutor messages**: when you send a message, photo, or document in AI Tutor, the content is sent **directly from your device to the AI provider you configured** (Google Gemini, OpenAI, Groq, OpenRouter, or a custom endpoint you entered) to generate a reply. It is never sent to the app developer.
- **Web Search**: if you add a Tavily API key, your search query is sent to Tavily's API. If no key is set, the query goes to DuckDuckGo's public Instant Answer API.
- **Links**: opening a link uses your browser; no data is collected by the app.

### 3. Permissions and why they are used

| Permission | Purpose |
|---|---|
| **Accessibility Service** | Detects which app is in the foreground **only while a focus session is active**, so non-allowed apps can be blocked. It does not read keystrokes, passwords, messages, or notifications, and it never sends this data anywhere. |
| **Usage Access** | Reads per-app screen-time totals for the Usage report screen. Optional; everything works without it except that screen. |
| **Notifications** | Shows the focus timer, completion, and the optional daily reminder. |
| **Foreground Service** | Keeps the focus timer counting with a persistent notification. |
| **Internet** | Required only by AI Tutor and Web Search. |
| **Boot completed** | Re-arms your daily reminder after the phone restarts. |

### 4. Backups (Android Auto Backup / device transfer)

Your API keys and AI chat history are **excluded from Android cloud backup and device-to-device transfer** (see `app/src/main/res/xml/backup_rules.xml` and `data_extraction_rules.xml`), so they never leave the device through Android's backup system. Other local preferences (focus stats, routine tasks) may be included in Android backups handled by Google.

### 5. Children

The app does not knowingly collect personal information from children.

### 6. Third parties

The only third parties that receive data are the AI/search providers **you** choose and configure (Google, OpenAI, Groq, OpenRouter, Tavily, DuckDuckGo), governed by their own privacy policies.

### 7. Changes & contact

If this policy changes, it will be updated in this file in the repository. Questions: open an issue at [github.com/uzumaki926/Smart-Focus-AI](https://github.com/uzumaki926/Smart-Focus-AI).

---

## हिन्दी (Hindi)

Smart Focus AI एक फोकस / ऐप-ब्लॉकर और AI-ट्यूटर ऐप है। यह नीति बताती है कि ऐप कौन-सा डेटा एक्सेस करता है, कहाँ रहता है, और क्या आपके डिवाइस से बाहर जाता है।

### 1. जो डेटा सिर्फ आपके डिवाइस पर रहता है

ऐप का अपना कोई सर्वर नहीं है और यह कोई एनालिटिक्स या टेलीमेट्री डेवलपर को नहीं भेजता। निम्नलिखित डेटा फोन के ऐप-स्टोरेज में ही रहता है:

- फोकस सेशन स्थिति और स्टैट्स (टाइमर, आज का फोकस समय, सेशन काउंट, लोग)।
- रूटीन टास्क और डेली रिमाइंडर शेड्यूल।
- अनुमति-स्लॉट (फोकस के दौरान अनुमत ऐप्स के नाम)।
- यूज़ेज़ स्क्रीन-टाइम रिपोर्ट — केवल *Usage Access* अनुमति देने के बाद; 90 दिन में पुरानी रिपोर्ट हट जाती हैं।
- AI ट्यूटर सेटिंग्स: AI प्रोवाइडर API कुंजियाँ, मॉडल ID, कस्टम URL, Tavily कुंजी और चैट इतिहास — ऐप की निजी SharedPreferences (`smart_focus_ai_tutor`) में।

### 2. जो डेटा डिवाइस से बाहर जाता है (केवल फीचर इस्तेमाल करने पर)

- **AI ट्यूटर संदेश**: आप जो संदेश, फोटो या डॉक्यूमेंट भेजते हैं, वह **सीधे आपके डिवाइस से आपके द्वारा चुने गए AI प्रोवाइडर** (Google Gemini, OpenAI, Groq, OpenRouter या आपका कस्टम एंडपॉइंट) को जाता है — डेवलपर को कभी नहीं।
- **वेब सर्च**: Tavily कुंजी हो तो सवाल Tavily API को जाता है; कुंजी न हो तो DuckDuckGo की पब्लिक API को।
- **लिंक**: लिंक आपके ब्राउज़र में खुलते हैं।

### 3. अनुमतियाँ और उनका उपयोग

- **Accessibility सेवा**: केवल फोकस सेशन के दौरान फोरग्राउंड ऐप पहचानती है ताकि अनुमत ऐप्स को छोड़कर बाकी ब्लॉक हो सकें। यह कीस्ट्रोक, पासवर्ड, संदेश या नोटिफ़िकेशन नहीं पढ़ती और कहीं भेजती नहीं।
- **Usage Access**: केवल Usage रिपोर्ट स्क्रीन के लिए प्रति-ऐप स्क्रीन-टाइम। वैकल्पिक।
- **Notifications**: फोकस टाइमर, पूर्णता और वैकल्पिक डेली रिमाइंडर दिखाने के लिए।
- **Foreground Service**: टाइमर को चलाते रहने के लिए।
- **Internet**: केवल AI ट्यूटर और वेब सर्च के लिए।
- **Boot completed**: फोन रीस्टार्ट के बाद डेली रिमाइंडर दोबारा सेट करने के लिए।

### 4. बैकअप

आपकी API कुंजियाँ और AI चैट इतिहास **एंड्रॉइड क्लाउड बैकअप और डिवाइस-ट्रांसफर से बाहर रखे गए हैं** (देखें `backup_rules.xml` और `data_extraction_rules.xml`) — वे एंड्रॉइड बैकअप सिस्टम से कभी बाहर नहीं जाते।

### 5. तीसरे पक्ष

डेटा केवल उन AI/सर्च प्रोवाइडर्स को जाता है जो **आपने** खुद चुने और कॉन्फ़िगर किए हैं (Google, OpenAI, Groq, OpenRouter, Tavily, DuckDuckGo) — उनकी अपनी गोपनीयता नीति लागू होती है।

### 6. संपर्क

कोई सवाल हो तो रिपॉज़िटरी पर इश्यू खोलें: [github.com/uzumaki926/Smart-Focus-AI](https://github.com/uzumaki926/Smart-Focus-AI)।
