package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

internal enum class DedicatedImageProvider(
    val id: String,
    val displayName: String,
    val signupUrl: String,
    val autoModelSummary: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare Workers AI",
        signupUrl = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai",
        autoModelSummary = "FLUX.1-schnell ≤720p diagrams (backup: Phoenix 1.0, Lucid Origin, SDXL)"
    ),
    POLLINATIONS(
        id = "pollinations",
        displayName = "Pollinations.ai",
        signupUrl = "https://enter.pollinations.ai",
        autoModelSummary = "FLUX (auto backup: Z-Image, FLUX Klein)"
    ),
    HUGGINGFACE(
        id = "huggingface",
        displayName = "Hugging Face",
        signupUrl = "https://huggingface.co/settings/tokens",
        autoModelSummary = "FLUX.1-schnell (auto backup: SDXL, FLUX.1-dev)"
    )
}

internal data class ParsedImageApiConfig(
    val provider: DedicatedImageProvider,
    val token: String,
    val accountId: String = ""
) {
    val needsAccountId: Boolean
        get() = provider == DedicatedImageProvider.CLOUDFLARE && accountId.isBlank()

    val isComplete: Boolean
        get() = token.isNotBlank() && !needsAccountId
}

internal data class GeneratedImageResult(
    val localPath: String,
    val engineLabel: String,
    val revisedPrompt: String = "",
    val widthPx: Int = 0,
    val heightPx: Int = 0
)

private const val MAX_API_GEN_IMAGE_BYTES = 12 * 1024 * 1024
private const val NEGATIVE_TEXTBOOK_PROMPT =
    "text, words, letters, typography, labels, captions, titles, numbers, annotations, handwriting, gibberish, misspelled text, watermark, signature, arrows, callout lines, photorealistic, 3d render, photography, camera lens, ultra hd photo, glossy, dark background, shadows, neon, frame clutter"

/**
 * Strictly **API-Key-Only & Study-Only (≤720p)** Textbook Diagram & Graph Generator.
 *
 * - Rejects non-educational prompts (wallpapers, cars, anime, gaming logos, celebrities, romance, memes, etc.)
 *   before spending API credits.
 * - **Maths equation graphs (`MATH_GRAPH`)**: exact `720×540` coordinate Canvas plot with grid, axes,
 *   tick numbers, key `(x, y)` coordinates & equation — zero extra part-name clutter.
 * - **Physics optics ray diagrams (`OPTICS_RAY`)**: exact `720×480` NCERT mirror/lens/prism/glass-slab
 *   diagram with real-formula rays & crisp straight pointer-line labels.
 * - **Timelines & Flowcharts (`TIMELINE`, `FLOWCHART`)**: LLM JSON → crisp `≤720p` vector textbook diagram.
 * - **Labeled 2D Textbook Diagrams (`LABELED_DIAGRAM`, e.g. Stomata, Heart, Cell, Atom, Water Cycle)**:
 *   flat 2D NCERT school textbook illustration via user's connected API key (`Cloudflare`, `Hugging Face`,
 *   `Pollinations`, `Gemini`, `OpenAI`, `OpenRouter`), downscaled & plated strictly to **`≤ 720px`** with
 *   clean real-font title header and exact-spelling part key.
 */
internal object GuruApiImageGenerator {

    const val CLOUDFLARE_KEY_URL = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai"
    const val HUGGINGFACE_KEY_URL = "https://huggingface.co/settings/tokens"
    const val POLLINATIONS_KEY_URL = "https://enter.pollinations.ai"

    /**
     * Auto-detects the image generation provider from the pasted dedicated API key so the user
     * only needs a single key box (optional Account ID only for Cloudflare).
     * Also supports pasting `accountId:apiToken` directly for Cloudflare.
     */
    fun parseDedicatedImageApiConfig(
        rawKey: String,
        rawCloudflareAccountId: String = ""
    ): ParsedImageApiConfig? {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return null

        val lower = clean.lowercase()
        if (lower.startsWith("hf_")) {
            return ParsedImageApiConfig(DedicatedImageProvider.HUGGINGFACE, clean)
        }
        if (lower.startsWith("sk_") || lower.startsWith("pk_")) {
            return ParsedImageApiConfig(DedicatedImageProvider.POLLINATIONS, clean)
        }

        val colonIdx = clean.indexOf(':')
        if (colonIdx in 16..48 && colonIdx < clean.length - 8) {
            val possibleAcc = clean.substring(0, colonIdx).trim()
            val possibleTok = clean.substring(colonIdx + 1).trim()
            if (possibleAcc.all { it.isLetterOrDigit() || it == '-' || it == '_' } && possibleTok.isNotBlank()) {
                return ParsedImageApiConfig(
                    provider = DedicatedImageProvider.CLOUDFLARE,
                    token = possibleTok,
                    accountId = possibleAcc
                )
            }
        }

        return ParsedImageApiConfig(
            provider = DedicatedImageProvider.CLOUDFLARE,
            token = clean,
            accountId = rawCloudflareAccountId.trim()
        )
    }

    fun hasAnyImageCapableApiKey(
        dedicatedImageKey: String,
        dedicatedCfAccountId: String,
        savedKeys: Map<String, String>,
        savedChatCfAccountId: String
    ): Boolean {
        val dedicated = parseDedicatedImageApiConfig(dedicatedImageKey, dedicatedCfAccountId)
        if (dedicated?.isComplete == true) return true
        if (!savedKeys["cloudflare"].isNullOrBlank() && savedChatCfAccountId.isNotBlank()) return true
        if (!savedKeys["gemini"].isNullOrBlank()) return true
        if (!savedKeys["openai"].isNullOrBlank()) return true
        if (!savedKeys["openrouter"].isNullOrBlank()) return true
        return false
    }

    /** True when user has ANY connected API key (including chat-only keys for structured graphs/ray diagrams/timelines/flowcharts). */
    fun hasAnyConnectedApiKey(
        dedicatedImageKey: String,
        dedicatedCfAccountId: String,
        savedKeys: Map<String, String>,
        savedChatCfAccountId: String
    ): Boolean {
        if (hasAnyImageCapableApiKey(dedicatedImageKey, dedicatedCfAccountId, savedKeys, savedChatCfAccountId)) return true
        return savedKeys.any { (id, k) ->
            k.isNotBlank() && (id != "cloudflare" || savedChatCfAccountId.isNotBlank())
        }
    }

    /** True if the prompt can be rendered directly as an exact structured vector NCERT diagram/graph/ray/timeline/flowchart using any connected API key. */
    fun isStructuredVectorStudyPrompt(prompt: String): Boolean {
        val decision = GuruStudyImagePolicy.evaluateStudyPrompt(prompt)
        if (!decision.allowed) return false
        if (GuruNcertVectorCatalog.matchTopicKey(prompt) != null) return true
        return when (decision.kind) {
            StudyVisualKind.OPTICS_RAY -> OpticsRaySpecParser.parse(prompt) != null
            StudyVisualKind.MATH_GRAPH -> MathExprParser.extractEquations(prompt).isNotEmpty()
            StudyVisualKind.TIMELINE, StudyVisualKind.FLOWCHART -> true
            else -> false
        }
    }

    fun generate(
        context: Context,
        prompt: String,
        preferredProviderId: String = "",
        dedicatedImageKey: String = "",
        dedicatedCfAccountId: String = "",
        savedKeys: Map<String, String> = emptyMap(),
        savedChatCfAccountId: String = "",
        onStageUpdate: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): Result<GeneratedImageResult> {
        val cleanPrompt = prompt.trim().take(2_000)
        if (cleanPrompt.isBlank()) {
            return Result.failure(Exception("Image prompt is empty."))
        }

        // Strict API-Key-Only gate (zero keyless bypass even for vector graphs/ray diagrams)
        if (!hasAnyConnectedApiKey(dedicatedImageKey, dedicatedCfAccountId, savedKeys, savedChatCfAccountId)) {
            return Result.failure(
                Exception(
                    "Add your API key in Settings to create study diagrams and graphs " +
                        "(Cloudflare FLUX / Hugging Face / Pollinations, or Gemini / OpenAI / OpenRouter)."
                )
            )
        }

        // Step 1: Fast deterministic Study-Only Policy evaluation
        val decision = GuruStudyImagePolicy.evaluateStudyPrompt(cleanPrompt)
        if (!decision.allowed && !decision.needsLlmCheck) {
            return Result.failure(
                StudyImagePolicyBlockedException(
                    GuruStudyImagePolicy.buildRejectionMessage(cleanPrompt, decision.rejectionReason)
                )
            )
        }

        val dedicated = parseDedicatedImageApiConfig(dedicatedImageKey, dedicatedCfAccountId)

        // Pencil / hand-drawn sketch requests: render in graphite monochrome, never colorful.
        val pencilStyle = GuruIntentRouter.isPencilSketchRequest(cleanPrompt)

        // Step 2: Exact Physics Optics Ray Diagram (720×480 NCERT Canvas with real mirror/lens formula & leader-line labels)
        if (decision.allowed && decision.kind == StudyVisualKind.OPTICS_RAY) {
            val raySpec = OpticsRaySpecParser.parse(cleanPrompt)
            if (raySpec != null) {
                onStageUpdate("Drawing exact ray diagram (720×480)...")
                val rendered = GuruStudyDiagramRenderer.renderOpticsRayDiagram(context, raySpec)
                val bp = StudyDiagramBlueprint(
                    allowed = true,
                    kind = StudyVisualKind.OPTICS_RAY,
                    subject = "Physics",
                    title = raySpec.title,
                    needsLabels = true,
                    parts = emptyList(),
                    visualPrompt = cleanPrompt
                )
                val caption = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                    blueprint = bp,
                    resolutionLabel = "${rendered.width}×${rendered.height}",
                    extraSummary = rendered.summaryMarkdown
                )
                return Result.success(
                    GeneratedImageResult(
                        localPath = rendered.path,
                        engineLabel = "Optics Ray Diagram · ${rendered.width}×${rendered.height}",
                        revisedPrompt = caption,
                        widthPx = rendered.width,
                        heightPx = rendered.height
                    )
                )
            }
        }

        // Step 3: Exact Mathematical Equation Graph (720×540 Canvas — numbers, axes & equation ONLY!)
        if (decision.allowed && decision.kind == StudyVisualKind.MATH_GRAPH) {
            val equations = MathExprParser.extractEquations(cleanPrompt)
            if (equations.isNotEmpty()) {
                onStageUpdate("Plotting exact equation graph (720×540)...")
                val rendered = GuruStudyDiagramRenderer.renderMathGraph(context, equations, decision.title)
                if (rendered != null) {
                    val bp = StudyDiagramBlueprint(
                        allowed = true,
                        kind = StudyVisualKind.MATH_GRAPH,
                        subject = "Mathematics",
                        title = decision.title,
                        needsLabels = false,
                        parts = emptyList(),
                        visualPrompt = cleanPrompt
                    )
                    val caption = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                        blueprint = bp,
                        resolutionLabel = "${rendered.width}×${rendered.height}",
                        extraSummary = rendered.summaryMarkdown
                    )
                    return Result.success(
                        GeneratedImageResult(
                            localPath = rendered.path,
                            engineLabel = "Math Graph Plotter · ${rendered.width}×${rendered.height}",
                            revisedPrompt = caption,
                            widthPx = rendered.width,
                            heightPx = rendered.height
                        )
                    )
                }
            }
        }

        // Step 3b: Core NCERT Vector Diagrams (720×520 PNG — real Android font labels & exact dot-anchored pointer lines, 0% spelling mistakes!)
        val ncertKey = if (decision.allowed) GuruNcertVectorCatalog.matchTopicKey(cleanPrompt) else null
        if (ncertKey != null) {
            onStageUpdate(
                if (pencilStyle) "Sketching pencil-style ${ncertKey.subject} diagram (720×520)..."
                else "Drawing labeled ${ncertKey.subject} NCERT diagram (720×520)..."
            )
            val rendered = GuruNcertVectorDiagrams.render(context, ncertKey, cleanPrompt, pencilStyle = pencilStyle)
            val titleShown = if (ncertKey == NcertDiagramKey.ATOM_STRUCTURE) {
                val el = GuruNcertVectorCatalog.parseBohrElement(cleanPrompt)
                "Bohr Atomic Model — ${el.name} (${el.symbol}, Z = ${el.atomicNumber})"
            } else ncertKey.title
            val bp = StudyDiagramBlueprint(
                allowed = true,
                kind = StudyVisualKind.LABELED_DIAGRAM,
                subject = ncertKey.subject,
                title = titleShown,
                needsLabels = true,
                parts = ncertKey.partsSummary,
                visualPrompt = cleanPrompt
            )
            val caption = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                blueprint = bp,
                resolutionLabel = "${rendered.width}×${rendered.height}",
                extraSummary = rendered.summaryMarkdown
            )
            return Result.success(
                GeneratedImageResult(
                    localPath = rendered.path,
                    engineLabel = if (pencilStyle) "Pencil Sketch Diagram · ${rendered.width}×${rendered.height}"
                        else "NCERT Vector Diagram · ${rendered.width}×${rendered.height}",
                    revisedPrompt = caption,
                    widthPx = rendered.width,
                    heightPx = rendered.height
                )
            )
        }

        if (isCancelled()) return Result.failure(Exception("Generation stopped."))

        // Step 4: Fast LLM Study Blueprint planning (verifies ambiguous topics + supplies exact NCERT part names / curves / timeline / flowchart)
        val fallbackBp = GuruStudyImagePolicy.buildFallbackBlueprint(decision, cleanPrompt)
        val shouldCallLlm = decision.needsLlmCheck ||
            decision.kind == StudyVisualKind.TIMELINE ||
            decision.kind == StudyVisualKind.FLOWCHART ||
            decision.kind == StudyVisualKind.MATH_GRAPH ||
            fallbackBp.parts.isEmpty()

        val llmBp = if (shouldCallLlm) {
            onStageUpdate("Planning study diagram & labels...")
            planStudyBlueprintViaApi(
                rawPrompt = cleanPrompt,
                decision = decision,
                dedicated = dedicated,
                savedKeys = savedKeys,
                savedChatCfAccountId = savedChatCfAccountId,
                preferredProviderId = preferredProviderId,
                isCancelled = isCancelled
            )
        } else null

        if (isCancelled()) return Result.failure(Exception("Generation stopped."))

        // Enforce strict study-only result from LLM check
        if (llmBp != null && !llmBp.allowed) {
            return Result.failure(
                StudyImagePolicyBlockedException(
                    GuruStudyImagePolicy.buildRejectionMessage(cleanPrompt, llmBp.rejectionReason)
                )
            )
        }
        if (decision.needsLlmCheck && llmBp == null) {
            return Result.failure(
                StudyImagePolicyBlockedException(
                    GuruStudyImagePolicy.buildRejectionMessage(cleanPrompt, decision.rejectionReason)
                )
            )
        }

        val blueprint = llmBp?.let { bp ->
            // If we also have curated NCERT parts for a known topic and LLM returned none, merge them in
            if (bp.parts.isEmpty() && fallbackBp.parts.isNotEmpty() && bp.kind == StudyVisualKind.LABELED_DIAGRAM) {
                bp.copy(parts = fallbackBp.parts)
            } else bp
        } ?: fallbackBp

        // Step 5: Render crisp ≤720p vector Timeline / Flowchart / Conceptual Graph when LLM returned structured data
        if (blueprint.kind == StudyVisualKind.TIMELINE && blueprint.timelineEvents.size >= 2) {
            onStageUpdate("Drawing timeline diagram (720×460)...")
            val rendered = GuruStudyDiagramRenderer.renderTimelineDiagram(
                context, blueprint.title, blueprint.subject, blueprint.timelineEvents
            )
            if (rendered != null) {
                val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                    blueprint, "${rendered.width}×${rendered.height}", rendered.summaryMarkdown
                )
                return Result.success(
                    GeneratedImageResult(rendered.path, "Timeline Diagram · ${rendered.width}×${rendered.height}", cap, rendered.width, rendered.height)
                )
            }
        }
        if (blueprint.kind == StudyVisualKind.FLOWCHART && blueprint.flowchartNodes.size >= 2) {
            onStageUpdate("Drawing flowchart diagram (≤720p)...")
            val rendered = GuruStudyDiagramRenderer.renderFlowchartDiagram(
                context, blueprint.title, blueprint.subject, blueprint.flowchartNodes
            )
            if (rendered != null) {
                val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                    blueprint, "${rendered.width}×${rendered.height}"
                )
                return Result.success(
                    GeneratedImageResult(rendered.path, "Flowchart Diagram · ${rendered.width}×${rendered.height}", cap, rendered.width, rendered.height)
                )
            }
        }
        if (blueprint.kind == StudyVisualKind.MATH_GRAPH && blueprint.curveGraphSpec != null) {
            val gSpec = blueprint.curveGraphSpec
            val parsedEqs = gSpec.equationStrings.flatMap { MathExprParser.extractEquations(it) }.take(3)
            val rendered = if (parsedEqs.isNotEmpty()) {
                onStageUpdate("Plotting equation graph (720×540)...")
                GuruStudyDiagramRenderer.renderMathGraph(context, parsedEqs, blueprint.title)
            } else {
                onStageUpdate("Drawing study graph (720×540)...")
                GuruStudyDiagramRenderer.renderConceptualGraph(context, gSpec)
            }
            if (rendered != null) {
                val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                    blueprint, "${rendered.width}×${rendered.height}", rendered.summaryMarkdown
                )
                return Result.success(
                    GeneratedImageResult(rendered.path, "Study Graph · ${rendered.width}×${rendered.height}", cap, rendered.width, rendered.height)
                )
            }
        }

        // Step 6: Flat 2D NCERT Textbook Diagram via user's connected Image API (strictly ≤ 720px!)
        // ALWAYS request a clean **TEXT-FREE** illustration for diffusion models (and whenever Vision
        // anchoring is available) so AI image models NEVER bake misspelled/garbled labels — instead
        // our Android Canvas compositor places 100% accurately spelled real-font labels & pointer lines!
        val textFreePrompt = buildString {
            if (pencilStyle) {
                append("Hand-drawn pencil sketch style, graphite shading, monochrome, white paper background, no color fill: ")
            }
            append(
                GuruStudyImagePolicy.composeImageApiPrompt(
                    blueprint,
                    compactLabels = true,
                    textFreeIllustration = true
                )
            )
        }
        val anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? =
            if (blueprint.kind == StudyVisualKind.LABELED_DIAGRAM && blueprint.parts.isNotEmpty()) {
                { rawBmp ->
                    if (isCancelled()) emptyList()
                    else {
                        onStageUpdate("Placing exact textbook labels...")
                        locateDiagramPartAnchorsViaVision(
                            bitmap = rawBmp,
                            blueprint = blueprint,
                            preferredProviderId = preferredProviderId,
                            savedKeys = savedKeys,
                            savedChatCfAccountId = savedChatCfAccountId,
                            dedicated = dedicated,
                            isCancelled = isCancelled
                        )
                    }
                }
            } else null

        val errors = mutableListOf<String>()

        onStageUpdate("Generating clean 2D ${blueprint.subject} diagram (≤720p)...")

        // 6a. Dedicated Image Generation API Key (highest priority)
        if (dedicated != null && dedicated.isComplete) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val res = when (dedicated.provider) {
                DedicatedImageProvider.CLOUDFLARE ->
                    generateViaCloudflare(context, dedicated.accountId, dedicated.token, textFreePrompt, blueprint, isCancelled, anchorLocator)
                DedicatedImageProvider.HUGGINGFACE ->
                    generateViaHuggingFace(context, dedicated.token, textFreePrompt, blueprint, isCancelled, anchorLocator)
                DedicatedImageProvider.POLLINATIONS ->
                    generateViaPollinationsKey(context, dedicated.token, textFreePrompt, blueprint, isCancelled, anchorLocator)
            }
            if (res.isSuccess) return res
            errors.add("${dedicated.provider.displayName}: ${res.exceptionOrNull()?.message.orEmpty()}")
        } else if (dedicated != null && dedicated.needsAccountId) {
            errors.add("Cloudflare Image key needs your Account ID in Settings.")
        }

        // 6b. Connected chat API providers that support image generation (preferred first)
        val baseOrder = listOf("cloudflare", "gemini", "openai", "openrouter")
        val ordered = buildList {
            if (preferredProviderId in baseOrder) add(preferredProviderId)
            baseOrder.forEach { if (it !in this) add(it) }
        }

        for (pid in ordered) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val key = savedKeys[pid]?.trim().orEmpty()
            if (key.isEmpty()) continue
            val res = when (pid) {
                "cloudflare" -> {
                    val acc = savedChatCfAccountId.trim()
                    if (acc.isEmpty()) continue
                    if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE &&
                        dedicated.token == key && dedicated.accountId == acc
                    ) continue
                    generateViaCloudflare(context, acc, key, textFreePrompt, blueprint, isCancelled, anchorLocator)
                }
                "gemini" -> generateViaGemini(context, key, textFreePrompt, blueprint, isCancelled, anchorLocator)
                "openai" -> generateViaOpenAi(context, key, textFreePrompt, blueprint, isCancelled, anchorLocator)
                "openrouter" -> generateViaOpenRouter(context, key, textFreePrompt, blueprint, isCancelled, anchorLocator)
                else -> continue
            }
            if (res.isSuccess) return res
            val label = when (pid) {
                "cloudflare" -> "Cloudflare"
                "gemini" -> "Gemini"
                "openai" -> "OpenAI"
                "openrouter" -> "OpenRouter"
                else -> pid
            }
            errors.add("$label: ${res.exceptionOrNull()?.message.orEmpty()}")
        }

        if (errors.isEmpty()) {
            return Result.failure(
                Exception(
                    "This diagram needs an image-capable API key. " +
                        "Add a Cloudflare FLUX / Hugging Face / Pollinations key " +
                        "or a Gemini / OpenAI / OpenRouter key in Settings."
                )
            )
        }
        return Result.failure(Exception(errors.first().take(320)))
    }

    /**
     * Lightweight, fast (≤14s) text LLM call using the user's own connected API key (including
     * Cloudflare Workers AI token with `@cf/meta/llama-3.1-8b-instruct-fast`, ~3–5 Neurons) to
     * classify ambiguous prompts & supply exact NCERT part labels / timeline / flowchart / curves.
     */
    private fun planStudyBlueprintViaApi(
        rawPrompt: String,
        decision: StudyImageDecision,
        dedicated: ParsedImageApiConfig?,
        savedKeys: Map<String, String>,
        savedChatCfAccountId: String,
        preferredProviderId: String,
        isCancelled: () -> Boolean
    ): StudyDiagramBlueprint? {
        val sysPrompt = GuruStudyImagePolicy.buildLlmBlueprintSystemPrompt()
        val userMsg = "User request: ${rawPrompt.take(320)}"

        // Try fastest text API keys first: user's preferred chat provider, then Groq/Cerebras/Gemini/OpenRouter/OpenAI/Mistral/Cloudflare
        val order = buildList {
            if (preferredProviderId.isNotBlank()) add(preferredProviderId)
            listOf("groq", "cerebras", "gemini", "cloudflare", "openrouter", "mistral", "openai").forEach {
                if (it !in this) add(it)
            }
        }

        for (pid in order) {
            if (isCancelled()) return null
            val key = savedKeys[pid]?.trim().orEmpty()
            if (pid == "cloudflare") {
                val cfAcc = savedChatCfAccountId.trim().ifBlank {
                    if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE) dedicated.accountId else ""
                }
                val cfTok = key.ifBlank {
                    if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE) dedicated.token else ""
                }
                if (cfAcc.isNotBlank() && cfTok.isNotBlank()) {
                    val raw = callCloudflareSmallLlm(cfAcc, cfTok, sysPrompt, userMsg)
                    if (!raw.isNullOrBlank()) {
                        GuruStudyImagePolicy.parseBlueprintJson(raw, decision)?.let { return it }
                    }
                }
                continue
            }
            if (key.isBlank()) continue
            val raw = when (pid) {
                "gemini" -> callGeminiSmallLlm(key, sysPrompt, userMsg)
                "groq" -> callOpenAiCompatSmallLlm("https://api.groq.com/openai/v1/chat/completions", key, "llama-3.1-8b-instant", sysPrompt, userMsg)
                    ?: callOpenAiCompatSmallLlm("https://api.groq.com/openai/v1/chat/completions", key, "openai/gpt-oss-20b", sysPrompt, userMsg)
                "cerebras" -> callOpenAiCompatSmallLlm("https://api.cerebras.ai/v1/chat/completions", key, "gpt-oss-120b", sysPrompt, userMsg)
                    ?: callOpenAiCompatSmallLlm("https://api.cerebras.ai/v1/chat/completions", key, "qwen-3.8-27b", sysPrompt, userMsg)
                "mistral" -> callOpenAiCompatSmallLlm("https://api.mistral.ai/v1/chat/completions", key, "mistral-small-latest", sysPrompt, userMsg)
                "openai" -> callOpenAiCompatSmallLlm("https://api.openai.com/v1/chat/completions", key, "gpt-6-luna", sysPrompt, userMsg)
                    ?: callOpenAiCompatSmallLlm("https://api.openai.com/v1/chat/completions", key, "gpt-5.4-mini", sysPrompt, userMsg)
                    ?: callOpenAiCompatSmallLlm("https://api.openai.com/v1/chat/completions", key, "gpt-4.1-mini", sysPrompt, userMsg)
                "openrouter" -> callOpenAiCompatSmallLlm(
                    "https://openrouter.ai/api/v1/chat/completions", key,
                    "google/gemma-4-31b-it:free", sysPrompt, userMsg, isOpenRouter = true
                ) ?: callOpenAiCompatSmallLlm(
                    "https://openrouter.ai/api/v1/chat/completions", key,
                    "openrouter/free", sysPrompt, userMsg, isOpenRouter = true
                )
                else -> null
            }
            if (!raw.isNullOrBlank()) {
                GuruStudyImagePolicy.parseBlueprintJson(raw, decision)?.let { return it }
            }
        }

        // Also check dedicated Cloudflare key if "cloudflare" wasn't tried yet
        if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE && dedicated.isComplete && savedKeys["cloudflare"].isNullOrBlank()) {
            val raw = callCloudflareSmallLlm(dedicated.accountId, dedicated.token, sysPrompt, userMsg)
            if (!raw.isNullOrBlank()) {
                GuruStudyImagePolicy.parseBlueprintJson(raw, decision)?.let { return it }
            }
        }
        return null
    }

    private fun callCloudflareSmallLlm(accountId: String, token: String, sys: String, user: String): String? {
        val cleanAcc = extractCloudflareAccountId(accountId) ?: return null
        val encodedAcc = URLEncoder.encode(cleanAcc, "UTF-8")
        val models = listOf(
            "@cf/zai-org/glm-4.7-flash",
            "@cf/openai/gpt-oss-20b",
            "@cf/meta/llama-3.1-8b-instruct-fast"
        )
        for (m in models) {
            var conn: HttpURLConnection? = null
            try {
                val url = "https://api.cloudflare.com/client/v4/accounts/$encodedAcc/ai/run/$m"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 14_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                val payload = JSONObject()
                    .put(
                        "messages",
                        JSONArray()
                            .put(JSONObject().put("role", "system").put("content", sys))
                            .put(JSONObject().put("role", "user").put("content", user))
                    )
                    .put("max_tokens", 520)
                    .put("temperature", 0.2)
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val res = JSONObject(body).optJSONObject("result")
                val txt = res?.optString("response").orEmpty()
                    .ifBlank {
                        res?.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("content").orEmpty()
                    }
                if (txt.isNotBlank()) return txt
            } catch (_: Exception) {
                // Non-fatal: fallback to next model or deterministic NCERT blueprint
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun callGeminiSmallLlm(apiKey: String, sys: String, user: String): String? {
        // Active Dec 2026 free-tier Gemini models (skipping deprecated 2.5-flash that 404s on new keys)
        val models = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-2.5-flash-lite"
        )
        for (modelId in models) {
            var conn: HttpURLConnection? = null
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 14_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                val payload = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", user)))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.2)
                            .put("maxOutputTokens", 1_024)
                            .put("responseMimeType", "application/json")
                    )
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code == 401 || code == 403) return null
                if (code !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val parts = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                val text = buildString {
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        if (p.optBoolean("thought", false)) continue
                        append(p.optString("text"))
                    }
                }.trim()
                if (text.isNotBlank()) return text
            } catch (_: Exception) {
                // try next active Gemini model
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun callOpenAiCompatSmallLlm(
        endpoint: String,
        apiKey: String,
        model: String,
        sys: String,
        user: String,
        isOpenRouter: Boolean = false
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 14_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
                if (isOpenRouter) {
                    setRequestProperty("HTTP-Referer", "https://github.com/uzumaki926/Smart-Focus-AI")
                    setRequestProperty("X-Title", "Smart Focus AI")
                }
            }
            val isOpenAi = usesOpenAiMaxCompletionTokens("", endpoint)
            val payload = JSONObject()
                .put("model", model)
                .put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", sys))
                        .put(JSONObject().put("role", "user").put("content", user))
                )
                .apply {
                    if (isOpenAi) {
                        put("max_completion_tokens", 520)
                    } else {
                        put("max_tokens", 520)
                    }
                    if (!isOpenAi || !isOpenAiFixedTemperatureModel(model)) {
                        put("temperature", 0.2)
                    }
                }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content")?.trim()?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun trimPromptAtWordBoundary(prompt: String, maxChars: Int): String {
        val clean = prompt.trim()
        if (clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace > (maxChars * 0.7).toInt()) cut.substring(0, lastSpace).trimEnd(',', ';') else cut
    }

    private fun generateViaCloudflare(
        context: Context,
        accountId: String,
        apiToken: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val cleanAcc = extractCloudflareAccountId(accountId)
            ?: return Result.failure(Exception("Invalid Cloudflare Account ID. Paste your 32-char hex Account ID or standard api.cloudflare.com endpoint URL."))
        val encodedAcc = URLEncoder.encode(cleanAcc, "UTF-8")
        // FLUX.1-schnell stays #1 (~58–77 neurons = ~130–173 free diagrams/day on 10K free tier).
        // Note: flux-1-schnell has a closed schema & rejects width/height (HTTP 400 code 5006),
        // so we omit width/height on it and downscale cleanly to ≤720px on-device!
        val models = listOf(
            "@cf/black-forest-labs/flux-1-schnell" to "FLUX.1-schnell",
            "@cf/leonardo/phoenix-1.0" to "Phoenix 1.0",
            "@cf/leonardo/lucid-origin" to "Lucid Origin",
            "@cf/stabilityai/stable-diffusion-xl-base-1.0" to "SDXL"
        )
        val fluxSteps = if (blueprint.kind == StudyVisualKind.LABELED_DIAGRAM) 5 else 4
        var lastError = "Cloudflare Workers AI image model unavailable."
        for ((modelId, friendlyName) in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                val url = "https://api.cloudflare.com/client/v4/accounts/$encodedAcc/ai/run/$modelId"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiToken")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.2 (Android Study Tutor)")
                }
                val payload = JSONObject().put("prompt", trimPromptAtWordBoundary(prompt, 2_000))
                when {
                    modelId.contains("flux-1-schnell") -> {
                        payload.put("steps", fluxSteps)
                    }
                    modelId.contains("phoenix-1.0") -> {
                        payload.put("width", 640)
                        payload.put("height", 512)
                        payload.put("num_steps", 16)
                        payload.put("guidance", 4)
                        payload.put("negative_prompt", NEGATIVE_TEXTBOOK_PROMPT)
                    }
                    modelId.contains("lucid-origin") -> {
                        payload.put("width", 640)
                        payload.put("height", 512)
                        payload.put("steps", 16)
                    }
                    else -> {
                        payload.put("width", 640)
                        payload.put("height", 512)
                        payload.put("num_steps", 18)
                        payload.put("negative_prompt", NEGATIVE_TEXTBOOK_PROMPT)
                    }
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val contentType = conn.contentType.orEmpty().lowercase()
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }.getOrDefault("")
                    lastError = redactKnownSecretPatterns(redactSecret(redactSecret("HTTP $code: ${errText.take(180)}", apiToken), cleanAcc))
                    if (code == 401 || code == 403) break
                    continue
                }
                val rawBytes = readBoundedStream(conn)
                val imgBytes = if (contentType.contains("json") || rawBytes.firstOrNull() == '{'.code.toByte()) {
                    val root = JSONObject(String(rawBytes, Charsets.UTF_8))
                    val b64 = root.optJSONObject("result")?.optString("image").orEmpty()
                        .ifBlank { root.optString("image").orEmpty() }
                    if (b64.isBlank()) {
                        lastError = "Empty Cloudflare response for $friendlyName."
                        null
                    } else {
                        Base64.getMimeDecoder().decode(b64)
                    }
                } else {
                    rawBytes
                }
                if (imgBytes == null || imgBytes.isEmpty()) continue
                val rendered = decodeAndSaveStudyPlate(context, imgBytes, blueprint, anchorLocator)
                if (rendered != null) {
                    val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                        blueprint, "${rendered.width}×${rendered.height}"
                    )
                    return Result.success(
                        GeneratedImageResult(
                            rendered.path,
                            "Cloudflare AI · $friendlyName (${rendered.width}×${rendered.height})",
                            cap,
                            rendered.width,
                            rendered.height
                        )
                    )
                }
                lastError = "Could not decode Cloudflare image."
            } catch (e: Exception) {
                lastError = redactKnownSecretPatterns(redactSecret(redactSecret(e.message ?: "Cloudflare image error.", apiToken), cleanAcc))
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaGemini(
        context: Context,
        apiKey: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gemini-nano-banana-2.1" to "Nano Banana 2.1",
            "gemini-3.1-flash-lite-image" to "Gemini 3.1 Flash Lite Image",
            "gemini-3.1-flash-image" to "Gemini 3.1 Flash Image",
            "gemini-3-pro-image" to "Gemini 3 Pro Image"
        )
        var lastError = "Gemini image model unavailable."
        for ((model, label) in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                val encodedModel = URLEncoder.encode(model, "UTF-8")
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                val payload = JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt))
                            )
                        )
                    )
                    .put(
                        "generationConfig",
                        JSONObject().put(
                            "responseModalities",
                            JSONArray().put("TEXT").put("IMAGE")
                        )
                    )
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }
                if (code !in 200..299) {
                    lastError = redactForDisplay("HTTP $code: ${body.take(180)}", apiKey)
                    if (code == 401 || code == 403) break
                    continue
                }
                val parsed = extractGeminiImageBase64(body)
                if (parsed != null) {
                    val bytes = Base64.getMimeDecoder().decode(parsed.first)
                    val rendered = decodeAndSaveStudyPlate(context, bytes, blueprint, anchorLocator)
                    if (rendered != null) {
                        val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                            blueprint,
                            "${rendered.width}×${rendered.height}",
                            extraSummary = parsed.second.takeIf { it.isNotBlank() && blueprint.parts.isEmpty() }.orEmpty()
                        )
                        return Result.success(
                            GeneratedImageResult(rendered.path, "Google Gemini · $label (${rendered.width}×${rendered.height})", cap, rendered.width, rendered.height)
                        )
                    }
                }
                lastError = "Gemini returned no image data."
            } catch (e: Exception) {
                lastError = redactForDisplay(e.message ?: "Gemini image request failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaOpenAi(
        context: Context,
        apiKey: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gpt-image-2.6-flare",
            "gpt-image-2.6-sunburst",
            "gpt-image-2.5-flare",
            "gpt-image-2.5-sunburst",
            "gpt-image-2",
            "gpt-image-1.5",
            "gpt-image-1"
        )
        var lastError = "OpenAI image model unavailable."
        for (model in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://api.openai.com/v1/images/generations").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 75_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
                val payload = JSONObject()
                    .put("model", model)
                    .put("prompt", prompt)
                    .put("n", 1)
                    .put("size", "1024x1024")
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }
                if (code !in 200..299) {
                    lastError = redactForDisplay("HTTP $code: ${body.take(180)}", apiKey)
                    if (code == 401 || code == 403) break
                    continue
                }
                val dataObj = JSONObject(body).optJSONArray("data")?.optJSONObject(0)
                if (dataObj == null) {
                    lastError = "Empty OpenAI image response."
                    continue
                }
                val b64 = dataObj.optString("b64_json")
                val bytes = if (b64.isNotBlank()) {
                    Base64.getMimeDecoder().decode(b64)
                } else {
                    GuruWebMediaHelper.fetchImageBytes(dataObj.optString("url"), readTimeoutMs = 30_000)
                }
                if (bytes != null) {
                    val rendered = decodeAndSaveStudyPlate(context, bytes, blueprint, anchorLocator)
                    if (rendered != null) {
                        val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                            blueprint, "${rendered.width}×${rendered.height}"
                        )
                        return Result.success(
                            GeneratedImageResult(rendered.path, "OpenAI · $model (${rendered.width}×${rendered.height})", cap, rendered.width, rendered.height)
                        )
                    }
                }
                lastError = "Could not decode OpenAI image."
            } catch (e: Exception) {
                lastError = redactForDisplay(e.message ?: "OpenAI image failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    /**
     * Generates via OpenRouter's Unified Image API (`POST /api/v1/images`), discovering any
     * currently available image models dynamically (preferring free models when present).
     */
    private fun generateViaOpenRouter(
        context: Context,
        apiKey: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val candidates = discoverOpenRouterImageModels(apiKey).ifEmpty {
            listOf(
                "black-forest-labs/flux.2-klein-4b",
                "google/gemini-3.1-flash-lite-image",
                "google/gemini-3.1-flash-image"
            )
        }
        var lastError = "No image generation model succeeded on OpenRouter (accounts may need credits, or connect a Cloudflare/Hugging Face key)."
        for (modelId in candidates.take(4)) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://openrouter.ai/api/v1/images").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 75_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("HTTP-Referer", "https://github.com/uzumaki926/Smart-Focus-AI")
                    setRequestProperty("X-Title", "Smart Focus AI")
                }
                val payload = JSONObject()
                    .put("model", modelId)
                    .put("prompt", prompt)
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }
                if (code !in 200..299) {
                    lastError = redactForDisplay("HTTP $code: ${body.take(180)}", apiKey)
                    if (code == 401 || code == 403) break
                    continue
                }
                val dataObj = JSONObject(body).optJSONArray("data")?.optJSONObject(0) ?: continue
                val b64 = dataObj.optString("b64_json")
                val bytes = if (b64.isNotBlank()) {
                    Base64.getMimeDecoder().decode(b64)
                } else {
                    GuruWebMediaHelper.fetchImageBytes(dataObj.optString("url"), readTimeoutMs = 30_000)
                }
                if (bytes != null) {
                    val rendered = decodeAndSaveStudyPlate(context, bytes, blueprint, anchorLocator)
                    if (rendered != null) {
                        val short = AiAutoModelRouter.shortModelName(modelId)
                        val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                            blueprint, "${rendered.width}×${rendered.height}"
                        )
                        return Result.success(
                            GeneratedImageResult(rendered.path, "OpenRouter · $short (${rendered.width}×${rendered.height})", cap, rendered.width, rendered.height)
                        )
                    }
                }
            } catch (e: Exception) {
                lastError = redactForDisplay(e.message ?: "OpenRouter image error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    internal fun parseOpenRouterImageModels(jsonBody: String): List<String> = runCatching {
        val data = JSONObject(jsonBody).optJSONArray("data") ?: return emptyList()
        val scored = mutableListOf<Pair<String, Int>>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            val pricing = item.optJSONObject("pricing")
            val isFree = lower.endsWith(":free") ||
                (pricing?.optString("image", "").orEmpty().toDoubleOrNull()?.let { it == 0.0 } == true)
            var score = if (isFree) 200 else 50
            if (lower.contains("flux")) score += 25
            if (lower.contains("gemini") || lower.contains("nano-banana")) score += 22
            if (lower.contains("seedream")) score += 18
            if (lower.contains("schnell") || lower.contains("lite") || lower.contains("klein")) score += 10
            scored.add(id to score)
        }
        scored.sortedByDescending { it.second }.map { it.first }
    }.getOrDefault(emptyList())

    private fun discoverOpenRouterImageModels(apiKey: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://openrouter.ai/api/v1/images/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseOpenRouterImageModels(body)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun generateViaHuggingFace(
        context: Context,
        apiKey: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "black-forest-labs/FLUX.1-schnell" to "FLUX.1-schnell",
            "stabilityai/stable-diffusion-xl-base-1.0" to "SDXL",
            "black-forest-labs/FLUX.1-dev" to "FLUX.1-dev"
        )
        var lastError = "Hugging Face image model unavailable."
        for ((modelId, label) in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                val url = "https://router.huggingface.co/hf-inference/models/$modelId"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "image/jpeg, image/png, image/webp")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.2 (Android Study Tutor)")
                }
                val payload = JSONObject().put("inputs", trimPromptAtWordBoundary(prompt, 1_000))
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val cType = conn.contentType.orEmpty().lowercase()
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }.getOrDefault("")
                    lastError = redactForDisplay("HTTP $code: ${errText.take(180)}", apiKey)
                    if (code == 401 || code == 403 || code == 402) break
                    continue
                }
                if (cType.contains("json") || !isAcceptableImageContentType(conn.contentType)) {
                    lastError = "Hugging Face $label is warming up or returned non-image data."
                    continue
                }
                val bytes = readBoundedStream(conn)
                val rendered = decodeAndSaveStudyPlate(context, bytes, blueprint, anchorLocator)
                if (rendered != null) {
                    val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                        blueprint, "${rendered.width}×${rendered.height}"
                    )
                    return Result.success(
                        GeneratedImageResult(rendered.path, "Hugging Face · $label (${rendered.width}×${rendered.height})", cap, rendered.width, rendered.height)
                    )
                }
                lastError = "Could not decode Hugging Face image."
            } catch (e: Exception) {
                lastError = redactForDisplay(e.message ?: "Hugging Face image error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaPollinationsKey(
        context: Context,
        apiKey: String,
        prompt: String,
        blueprint: StudyDiagramBlueprint,
        isCancelled: () -> Boolean,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): Result<GeneratedImageResult> {
        val encoded = URLEncoder.encode(trimPromptAtWordBoundary(prompt, 700), "UTF-8").replace("+", "%20")
        val baseSeed = (System.currentTimeMillis() % 999_999L).toInt()
        val models = listOf("flux" to "FLUX", "zimage" to "Z-Image", "klein" to "FLUX Klein")
        var lastError = "Pollinations API image model unavailable."
        for ((idx, pair) in models.withIndex()) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val (modelId, label) = pair
            var conn: HttpURLConnection? = null
            try {
                // Request compact ≤720p directly to save latency & Pollen credits
                val url = "https://gen.pollinations.ai/image/$encoded?model=$modelId&width=720&height=540&seed=${baseSeed + idx}&nologo=true"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 50_000
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Accept", "image/jpeg, image/png, image/webp, image/*")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.2 (Android Study Tutor)")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = when (code) {
                        401, 403 -> "Invalid Pollinations API key (HTTP $code)."
                        402 -> "Pollinations balance exhausted (HTTP 402)."
                        429 -> "Pollinations rate limit reached (HTTP 429)."
                        else -> "Pollinations $label returned HTTP $code."
                    }
                    if (code == 401 || code == 402 || code == 403) break
                    continue
                }
                if (!isAcceptableImageContentType(conn.contentType)) {
                    lastError = "Pollinations $label returned non-image data."
                    continue
                }
                val bytes = readBoundedStream(conn)
                val rendered = decodeAndSaveStudyPlate(context, bytes, blueprint, anchorLocator)
                if (rendered != null) {
                    val cap = GuruStudyImagePolicy.buildDiagramCaptionMarkdown(
                        blueprint, "${rendered.width}×${rendered.height}"
                    )
                    return Result.success(
                        GeneratedImageResult(rendered.path, "Pollinations API · $label (${rendered.width}×${rendered.height})", cap, rendered.width, rendered.height)
                    )
                }
                lastError = "Invalid image data from Pollinations ($label)."
            } catch (e: Exception) {
                lastError = redactForDisplay(e.message ?: "Pollinations API error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(redactForDisplay(lastError, apiKey)))
    }

    /** Extracts `(base64Image, optionalCaption)` from a Gemini `:generateContent` response JSON. */
    internal fun extractGeminiImageBase64(responseBody: String): Pair<String, String>? = runCatching {
        val parts = JSONObject(responseBody)
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        var caption = ""
        var b64Found = ""
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            val txt = p.optString("text").trim()
            if (txt.isNotBlank()) caption = txt
            val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
            val b64 = inline?.optString("data").orEmpty()
            if (b64.isNotBlank() && b64Found.isBlank()) {
                b64Found = b64
            }
        }
        if (b64Found.isNotBlank()) b64Found to caption else null
    }.getOrNull()

    private fun readBoundedStream(conn: HttpURLConnection): ByteArray =
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n
                if (total > MAX_API_GEN_IMAGE_BYTES) throw Exception("Generated image exceeded 12 MB limit.")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }

    /**
     * Uses any connected **vision-capable** user API key to locate normalized `(x, y)` coordinates
     * of the expected diagram parts on a clean text-free AI illustration, so Android `Canvas` draws
     * **100% accurately spelled real-font labels** and straight dot-anchored pointer lines.
     *
     * Fast & fail-safe: shrinks bitmap to `<= 512px` JPEG, strict 10s read timeout, returns
     * `emptyList()` on any failure or `< 2` valid anchors (never draws guessed/wrong arrows!).
     */
    private fun locateDiagramPartAnchorsViaVision(
        bitmap: Bitmap,
        blueprint: StudyDiagramBlueprint,
        preferredProviderId: String,
        savedKeys: Map<String, String>,
        savedChatCfAccountId: String,
        dedicated: ParsedImageApiConfig?,
        isCancelled: () -> Boolean
    ): List<AnchoredDiagramLabel> {
        if (blueprint.parts.size < 2 || isCancelled()) return emptyList()
        val maxDim = 512
        val scale = kotlin.math.min(1.0, maxDim.toDouble() / kotlin.math.max(1, kotlin.math.max(bitmap.width, bitmap.height)))
        val sw = kotlin.math.max(64, (bitmap.width * scale).toInt())
        val sh = kotlin.math.max(64, (bitmap.height * scale).toInt())
        val small = if (sw != bitmap.width || sh != bitmap.height) Bitmap.createScaledBitmap(bitmap, sw, sh, true) else bitmap
        val b64 = try {
            val baos = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            Base64.getEncoder().encodeToString(baos.toByteArray())
        } catch (_: Exception) {
            return emptyList()
        } finally {
            if (small !== bitmap) small.recycle()
        }

        val prompt = GuruStudyImagePolicy.buildVisionAnchorPrompt(blueprint.title, blueprint.parts)
        val visionOrder = listOf("gemini", "openrouter", "openai", "mistral", "groq", "cerebras", "cloudflare")
        val ordered = buildList {
            if (preferredProviderId in visionOrder) add(preferredProviderId)
            visionOrder.forEach { if (it !in this) add(it) }
        }

        for (pid in ordered) {
            if (isCancelled()) return emptyList()
            val key = savedKeys[pid]?.trim().orEmpty()
            val raw = when (pid) {
                "gemini" -> if (key.isNotEmpty()) callGeminiVisionAnchor(key, b64, prompt) else null
                "openrouter" -> if (key.isNotEmpty()) callOpenAiCompatVisionAnchor(
                    "https://openrouter.ai/api/v1/chat/completions", key,
                    listOf("nvidia/nemotron-3.5-super-vl:free", "google/gemma-4-31b-it:free", "google/gemma-4-26b-a4b-it:free"),
                    b64, prompt, isOpenRouter = true
                ) else null
                "openai" -> if (key.isNotEmpty()) callOpenAiCompatVisionAnchor(
                    "https://api.openai.com/v1/chat/completions", key,
                    listOf("gpt-6-luna", "gpt-5.4-mini", "gpt-4.1-mini"),
                    b64, prompt
                ) else null
                "mistral" -> if (key.isNotEmpty()) callOpenAiCompatVisionAnchor(
                    "https://api.mistral.ai/v1/chat/completions", key,
                    listOf("mistral-small-latest", "mistral-large-latest"),
                    b64, prompt
                ) else null
                "groq" -> if (key.isNotEmpty()) callOpenAiCompatVisionAnchor(
                    "https://api.groq.com/openai/v1/chat/completions", key,
                    listOf("qwen/qwen3.8-27b"),
                    b64, prompt
                ) else null
                "cerebras" -> if (key.isNotEmpty()) callOpenAiCompatVisionAnchor(
                    "https://api.cerebras.ai/v1/chat/completions", key,
                    listOf("qwen-3.8-27b"),
                    b64, prompt
                ) else null
                "cloudflare" -> {
                    val rawAcc = savedChatCfAccountId.trim().ifEmpty {
                        if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE) dedicated.accountId else ""
                    }
                    val acc = extractCloudflareAccountId(rawAcc).orEmpty()
                    val tok = key.ifEmpty {
                        if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE) dedicated.token else ""
                    }
                    if (acc.isNotEmpty() && tok.isNotEmpty()) {
                        val encAcc = URLEncoder.encode(acc, "UTF-8")
                        callOpenAiCompatVisionAnchor(
                            "https://api.cloudflare.com/client/v4/accounts/$encAcc/ai/v1/chat/completions",
                            tok,
                            listOf("@cf/meta/llama-4-scout-17b-16e-instruct", "@cf/qwen/qwen3.8-27b"),
                            b64, prompt
                        )
                    } else null
                }
                else -> null
            } ?: continue

            val parsed = GuruStudyImagePolicy.parseVisionAnchorsJson(raw, blueprint.parts)
            if (parsed.size >= 2) return parsed
        }
        return emptyList()
    }

    private fun callGeminiVisionAnchor(apiKey: String, imageBase64: String, prompt: String): String? {
        val models = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
        for (m in models) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 6_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                val parts = JSONArray()
                    .put(JSONObject().put("text", prompt))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", imageBase64)))
                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.1)
                            .put("maxOutputTokens", 512)
                            .put("responseMimeType", "application/json")
                    )
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code == 401 || code == 403) return null
                if (code !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val outParts = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                val text = buildString {
                    for (i in 0 until outParts.length()) {
                        val p = outParts.optJSONObject(i) ?: continue
                        if (p.optBoolean("thought", false)) continue
                        append(p.optString("text"))
                    }
                }.trim()
                if (text.isNotBlank()) return text
            } catch (_: Exception) {
                // try next active vision model
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun callOpenAiCompatVisionAnchor(
        endpoint: String,
        apiKey: String,
        models: List<String>,
        imageBase64: String,
        prompt: String,
        isOpenRouter: Boolean = false
    ): String? {
        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 6_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    if (isOpenRouter) {
                        setRequestProperty("HTTP-Referer", "https://smartfocusai.app")
                        setRequestProperty("X-Title", "Smart Focus AI")
                    }
                }
                val contentArr = JSONArray()
                    .put(JSONObject().put("type", "text").put("text", prompt))
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64"))
                    )
                val isOpenAi = usesOpenAiMaxCompletionTokens("", endpoint)
                val payload = JSONObject()
                    .put("model", model)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
                    .apply {
                        if (!isOpenAi || !isOpenAiFixedTemperatureModel(model)) {
                            put("temperature", 0.1)
                        }
                        if (isOpenAi) {
                            put("max_completion_tokens", 512)
                        } else {
                            put("max_tokens", 512)
                        }
                    }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code == 401 || code == 403) return null
                if (code !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val msg = JSONObject(body).optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("message")?.optString("content", "")?.trim().orEmpty()
                if (msg.isNotBlank()) return msg
            } catch (_: Exception) {
                // try next model
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    /** Decodes raw bytes and frames/scales strictly to **≤ 720p** (`width <= 720 && height <= 720`). */
    private fun decodeAndSaveStudyPlate(
        context: Context,
        bytes: ByteArray,
        blueprint: StudyDiagramBlueprint,
        anchorLocator: ((Bitmap) -> List<AnchoredDiagramLabel>)? = null
    ): RenderedBitmapFile? {
        val bmp = GuruWebMediaHelper.decodeBoundedBitmap(bytes, MAX_STUDY_IMAGE_DIM_PX * 2) ?: return null
        if (bmp.width < 32 || bmp.height < 32) {
            bmp.recycle()
            return null
        }
        return try {
            val anchors = if (anchorLocator != null) {
                runCatching { anchorLocator(bmp) }.getOrDefault(emptyList())
            } else emptyList()
            GuruStudyDiagramRenderer.composeStudyDiagramPlate(context, bmp, blueprint, anchors)
        } finally {
            bmp.recycle()
        }
    }
}
