# Smart Focus AI — User Guide

Welcome to **Smart Focus AI**! This guide covers setting up the **Focus Timer & Screen Lock**, connecting a **free AI API key**, switching between **Auto-Select** and **manual models**, generating **study diagrams & math graphs**, and reading **photos/PDFs**.

---

## 1. Focus Timer & Screen Lock

1. **Choose a Focus Duration:** Pick a preset or custom timer on the Focus Hub screen and start your session.
2. **Optional Focus Lock:** Allow Display Over Other Apps to show the focus overlay when you leave an active session. You can skip or revoke it in Android Settings.
3. **Optional Screen Pinning:** Use the screen-pin control and follow Android's instructions to pin or unpin. System behavior and emergency access vary by device.
4. **Pause & Resume:** Pausing an ordinary session hides the overlay. Strict mode restricts pausing.
5. This version does not request Accessibility Service or Usage Access and does not track or block individual apps.

---

## 2. Setting Up a Free AI API Key (API-Key-Only Mode)

Smart Focus AI runs strictly on **your own encrypted API key** (stored locally with Android Keystore AES-256-GCM). Open **AI Tutor → ⚙️ Settings**, pick any provider below, tap its link to create a free key, paste it, and tap **Save All & Done**:

| Provider | Best For | Active Free-Tier Models (Dec 2026) | Free Key Link |
| --- | --- | --- | --- |
| **Google Gemini** | All-round study, 1M context, HD photo & PDF reading | `gemini-4-hydrogen`, `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`, `gemini-2.5-flash-lite` | [aistudio.google.com/apikey](https://aistudio.google.com/apikey) |
| **OpenRouter** | Multiple top `:free` models with one key | `nvidia/nemotron-3.5-super-vl:free`, `google/gemma-4-31b-it:free`, `google/gemma-4-26b-a4b-it:free`, `recursive/flint-v1.1:free`, `particle-ai/particle-1:free`, `nvidia/nemotron-3-ultra-550b-a55b:free`, `nvidia/nemotron-3.5-lightning:free`, `baidu/ernie-5.5-flash-preview:free`, `inclusionai/ling-3.2-flash:free`, `openrouter/free` | [openrouter.ai/settings/keys](https://openrouter.ai/settings/keys) |
| **Groq** | Ultra-fast instant doubts + Qwen 3.8 vision | `llama-3.3-70b-versatile`, `qwen/qwen3.8-27b` (vision), `openai/gpt-oss-120b`, `openai/gpt-oss-20b`, `llama-3.1-8b-instant` | [console.groq.com/keys](https://console.groq.com/keys) |
| **Cerebras** | Blazing fast tokens/sec + vision | `gpt-oss-120b`, `qwen-3.8-27b` (vision) | [cloud.cerebras.ai](https://cloud.cerebras.ai/) |
| **Cloudflare Workers AI** | 10,000 free Neurons/day + **Study Diagrams** | `@cf/meta/llama-4-scout-17b-16e-instruct` (vision), `@cf/qwen/qwen3.8-27b` (vision), `@cf/openai/gpt-oss-20b`, `@cf/openai/gpt-oss-120b`, `@cf/zai-org/glm-4.7-flash`, `@cf/meta/llama-3.3-70b-instruct-fp8-fast`, `@cf/meta/llama-3.2-11b-vision-instruct` *(needs Account ID + Token)* | [dash.cloudflare.com](https://dash.cloudflare.com/) |
| **Mistral AI** | Vision + large-context European models | `mistral-small-latest`, `mistral-large-latest`, `mistral-medium-latest`, `ministral-14b-latest`, `ministral-8b-latest`, `ministral-3b-latest` | [console.mistral.ai/api-keys](https://console.mistral.ai/api-keys) |
| **OpenAI** | Paid / API credit users | `gpt-6-luna`, `gpt-6.1-terra`, `gpt-6.2-sol`, `gpt-5.4-mini`, `gpt-4.1-mini`, `gpt-4o-mini` | [platform.openai.com/api-keys](https://platform.openai.com/api-keys) |

### Auto-Select vs Manual Model Chips
- **★ Auto (Best Free)** is **ON by default** for every provider. It inspects each message and automatically chooses the best active model for **Chat**, **Photo/Vision**, **Long PDF/Docs**, or **Deep Reasoning**, and retries automatically if a model hits a rate limit or quota.
- **Manual Selection:** Right underneath the Auto card, scroll the horizontal chip row to tap **any** specific active model (vision-capable models are tagged `· vision`).
- **Live Sync (`↻ Sync live`):** Tap the refresh chip at the end of a provider's model row to pull the latest active models directly from that provider's live `/models` API.
- **Auto-Migration:** Retired models (such as `gemini-2.5-flash`, `gemini-2.5-pro`, `gemini-2.0-flash`, Cerebras `llama-3.3-70b`, Mistral `open-mistral-nemo`, Groq `qwen/qwen3-32b`) are automatically switched back to **Auto** so your chats never get stuck on `HTTP 404`.

---

## 3. Study-Only Diagrams & Math Graphs

Smart Focus AI generates **educational/academic diagrams only** (non-study prompts like wallpapers, cars, anime, gaming logos, or celebrities are politely blocked to save your free API quota).

### How to Generate
Tap the **Study Diagram** chip in AI Tutor or simply type *"Draw a labeled diagram of..."* / *"Plot graph of..."*:

1. **Built-in NCERT-style vector diagrams (`720×520`, uses a connected key when routed through diagram generation):**
   - **Biology:** Stomata (Open & Closed), Plant Cell, Animal Cell, Human Heart, Neuron (Nerve Cell), Nephron, Photosynthesis, Parts of a Flower, Human Respiratory System, Human Digestive System, DNA Double Helix
   - **Chemistry:** Bohr Atomic Structure (**dynamic Z = 1 to 20**, e.g. Hydrogen, Carbon, Oxygen, Sodium, Chlorine, Calcium!)
   - **Physics:** Simple Electric Circuit (with Ammeter & Voltmeter)
   - **Geography / Astronomy:** Water Cycle, Layers of the Earth, Solar System
2. **Local mathematical equation graphs:**
   - Examples: `y = x^2 - 4`, `y = 2x + 3`, `y = sin(x)`, `y = cos(x)`, `y = x^3 - 3x`, `y = 2x + 1 and y = -x + 4`
   - Up to six parsed equations or inequalities with colored curves and a legend. Supported roots and pairwise intersections are approximate; strict inequalities use dashed boundaries. Verify important results against the equations.
   - Graph-only requests need no AI key. If a graph cannot be parsed, provide equations such as `y = x^2` and `y = 2x + 1`. Point-set plotting is not currently supported.
3. **Physics Optics Ray Diagrams (`720×480`):**
   - Concave/convex mirror & lens object positions (`at infinity`, `beyond C`, `at C`, `between C and F`, `at F`, `between F and P`), glass slab refraction, and prism dispersion.
4. **History Timelines & CS/Science Flowcharts (`≤720p`):**
   - Example: *"Timeline of Indian Freedom Movement 1857 to 1947"* or *"Flowchart to check prime number"*.
5. **Other Custom 2D Study Diagrams (via Cloudflare / Gemini / OpenAI / OpenRouter / HF / Pollinations key):**
   - Diffusion models render a **100% text-free** flat 2D textbook illustration (preventing garbled AI letters).
   - If you have any connected Vision-capable API key, Smart Focus AI locates exact anatomical coordinates and overlays **real Android system-font labels & dot-anchored leader lines** with exact textbook spelling!

---

## 4. Reading Textbook Photos, Worksheets & Documents

- **Camera / Gallery:** Tap the attachment button to snap or pick up to multiple photos. Images are EXIF-rotated properly and kept crisp for tiny formulas and handwriting.
- **Offline ML Kit OCR Fallback:** Bundled English (Latin) & Hindi (Devanagari) OCR runs completely offline — even if you only have a text-only API key connected, Smart Focus AI extracts the text on-device and sends it to your tutor automatically!
- **Documents:** Attach `.pdf`, `.docx`, `.txt`, `.md`, or `.csv` files for chapter summaries, MCQs, or doubt solving.

---

## 5. Study Modes, Revision & Exports

- **Study modes:** Choose a chip above the chat composer for the teaching style you want. The chosen mode is used for the next response; you can switch modes between messages.
- **Visual Sketch Notes / Mind Map:** Choose a visual mode or use the attachment menu, then ask about your topic. The tutor generates the text and the app turns its headings and key points into local image pages. Review the original answer too, since visual summaries can truncate long text.
- **Practice:** Open the quiz/flashcards in a tutor response. Retry missed flashcards, or open the local **Mistake Notebook** from the Tutor home to practice, review, mark mastered or delete missed quiz questions.
- **Separate chats:** A reply can continue generating while you open or start another chat. Stop only cancels the current chat's reply; partial text may be retained.
- Ask AI Tutor *"Create a PDF of..."* or *"Make slides / PPTX on..."* to generate formatted study files right on your phone, or use **Settings → Google Connectors** to optionally save to Google Drive/Docs/Sheets/Slides.

---

## 6. Quick Troubleshooting

| Issue | Quick Fix |
| --- | --- |
| **Gemini `HTTP 404` / model not found** | Ensure the model chip is set to **★ Auto (Best Free)** or pick `gemini-4-hydrogen` / `gemini-3.8-flash` / `gemini-3.5-flash-lite`. Older `gemini-2.5-flash` & `gemini-2.0-flash` keys return 404. |
| **Rate limit (`HTTP 429`)** | Keep **Auto** ON so Smart Focus AI jumps to backup models automatically, or add a second free key (e.g. Gemini + OpenRouter + Groq). |
| **Diagram says API key needed** | Math graphs can render locally without an AI key. For custom non-NCERT diagrams, **Cloudflare Workers AI** (`Account ID + Token`, 10K free Neurons/day) or **Gemini** works best. |
| **Focus overlay not visible** | Check Display Over Other Apps in Android Settings; it is optional. |
| **Want full Privacy Policy / Terms in-app?** | Open **Focus Hub → ⋮ menu → Privacy & Data Safety** or **AI Tutor → ⚙️ Settings → Privacy, Terms & Guide**. |
