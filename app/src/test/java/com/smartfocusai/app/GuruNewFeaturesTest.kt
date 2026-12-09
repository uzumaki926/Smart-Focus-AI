package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipFile

class GuruNewFeaturesTest {

    @Test
    fun aiImageGenerationIntentDetectsApiImagePromptsAndStripsLegacyTags() {
        // Explicit image generation prompts (EN / Hinglish / Hindi / slash command) route to user's API key
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("generate an image of a calm study desk"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("/imagine neon library in rain"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ek sunset ki photo banao"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("सोलर सिस्टम का चित्र बना दो"))
        assertEquals("neon library in rain", GuruIntentRouter.extractImageGenerationPrompt("/imagine neon library in rain"))

        // Non-image-gen prompts (optics, web diagram lookup, how-to, coding, explain, PDF) stay false
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("show me a diagram of human heart"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("convex mirror image formation"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("how to draw a cat picture"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("explain Newton's second law"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("create a pdf of optics notes"))

        // Legacy [GENERATE_IMAGE: ...] tags are cleanly stripped without crashing
        val rawReply = "Here is the concept explanation.\n\n[GENERATE_IMAGE: golden lion at sunrise]\n\nCheck real web diagrams above."
        val stripped = GuruIntentRouter.stripLegacyGenerateImageTags(rawReply)
        assertFalse(stripped.contains("GENERATE_IMAGE"))
        assertTrue(stripped.contains("Here is the concept explanation."))
        assertTrue(stripped.contains("Check real web diagrams above."))

        // Compatibility alias matches explicit detection
        assertTrue(GuruIntentRouter.isLegacyAiArtPrompt("/imagine solar system"))
        assertTrue(GuruIntentRouter.isLegacyAiArtPrompt("generate an image of mitochondria"))
        assertFalse(GuruIntentRouter.isLegacyAiArtPrompt("explain Newton's second law"))
    }

    @Test
    fun wordLimitEnforces2000WordInputCapAndReadingTime() {
        assertEquals(2_000, GuruWordLimit.MAX_USER_PROMPT_WORDS)
        assertEquals(5_000, GuruWordLimit.MAX_AI_ANSWER_WORDS)
        assertEquals(0, GuruWordLimit.countWords("   "))
        assertEquals(4, GuruWordLimit.countWords("hello   world\nfrom  india"))

        val exact2000 = (1..2_000).joinToString(" ") { "word$it" }
        val (clampedExact, trimmedExact) = GuruWordLimit.clampToMaxWords(exact2000, 2_000)
        assertFalse(trimmedExact)
        assertEquals(2_000, GuruWordLimit.countWords(clampedExact))

        val over2050 = (1..2_050).joinToString(" ") { "word$it" }
        val (clampedOver, trimmedOver) = GuruWordLimit.clampToMaxWords(over2050, 2_000)
        assertTrue(trimmedOver)
        assertEquals(2_000, GuruWordLimit.countWords(clampedOver))
        assertTrue(clampedOver.endsWith("word2000"))

        assertEquals(1, GuruWordLimit.estimateReadingMinutes(120))
        assertEquals(5, GuruWordLimit.estimateReadingMinutes(1_000))
    }

    @Test
    fun webMediaHelperValidatesContentTypesAndExportNames() {
        assertTrue(isAcceptableImageContentType("image/jpeg"))
        assertTrue(isAcceptableImageContentType("image/png; charset=binary"))
        assertTrue(isAcceptableImageContentType("image/webp"))
        assertTrue(isAcceptableImageContentType(null))
        assertFalse(isAcceptableImageContentType("text/html; charset=utf-8"))
        assertFalse(isAcceptableImageContentType("application/json"))

        val safe = sanitizeExportFileName("Heart / Diagram: 2026?", "study_img")
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("?"))
        assertTrue(safe.isNotBlank())
    }

    @Test
    fun extractWebImageTagsStripsTagsAndDeduplicates() {
        val raw = """
            ## Purn Antarik Parvartan
            Jab prakash saghan madhyam se viral madhyam me jata hai...

            [WEB_IMAGE: Total internal reflection diagram]
            [WEB_IMAGE: total internal reflection diagram]
            [WEB_IMAGE: Optical fiber refraction]
        """.trimIndent()
        val (clean, queries) = GuruIntentRouter.extractWebImageTags(raw)
        assertFalse(clean.contains("WEB_IMAGE"))
        assertTrue(clean.contains("Purn Antarik Parvartan"))
        assertEquals(listOf("Total internal reflection diagram", "Optical fiber refraction"), queries)
    }

    @Test
    fun expandConceptQueryMapsHinglishPhysicsAndBiology() {
        assertEquals(
            "Total internal reflection",
            GuruIntentRouter.expandConceptQueryForImages("purn antarik parvartan ko samjhaao")
        )
        assertEquals(
            "Photosynthesis",
            GuruIntentRouter.expandConceptQueryForImages("prakash sanshleshan kya hai")
        )
        assertEquals(
            "Human heart anatomy",
            GuruIntentRouter.expandConceptQueryForImages("manav hriday diagram dikhao")
        )
    }

    @Test
    fun autoWebSearchSkipsGreetingsMathAndImageGen() {
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("hi", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("Hello!", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("namaste", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("24 * 17 + 5", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("generate an image of a cat", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("summarize this", hasAttachedDocument = true, hasAttachedImage = false))

        assertTrue(GuruIntentRouter.shouldAutoWebSearch("purn antarik parvartan ko samjhaao", false, false))
        assertTrue(GuruIntentRouter.shouldAutoWebSearch("latest ISRO Chandrayaan mission updates", false, false))
        assertTrue(GuruIntentRouter.shouldAutoWebSearch("search web for this topic", hasAttachedDocument = true, hasAttachedImage = false))
    }

    @Test
    fun pdfAndSlidesIntentsDetectEnglishAndHinglish() {
        assertTrue(GuruIntentRouter.isPdfExportRequest("iska pdf bana do"))
        assertTrue(GuruIntentRouter.isPdfExportRequest("create a pdf of Newton's laws"))
        assertTrue(GuruIntentRouter.isPdfExportRequest("पीडीएफ बना दो"))
        assertFalse(GuruIntentRouter.isPdfExportRequest("explain Newton's laws"))

        // Previous-answer vs whole-chat vs brand-new-topic PDF classification
        assertTrue(GuruIntentRouter.isPreviousAnswerPdfRequest("iska pdf bana do"))
        assertTrue(GuruIntentRouter.isPreviousAnswerPdfRequest("pdf bana do"))
        assertTrue(GuruIntentRouter.isPreviousAnswerPdfRequest("convert this to pdf"))
        assertTrue(GuruIntentRouter.isPreviousAnswerPdfRequest("पीडीएफ बना दो"))
        assertFalse(GuruIntentRouter.isPreviousAnswerPdfRequest("Newton's laws ka pdf bana do"))
        assertFalse(GuruIntentRouter.isPreviousAnswerPdfRequest("create a pdf on photosynthesis"))
        assertFalse(GuruIntentRouter.isPreviousAnswerPdfRequest("is chat ka pdf bana do"))

        assertTrue(GuruIntentRouter.isWholeChatPdfRequest("is chat ka pdf bana do"))
        assertTrue(GuruIntentRouter.isWholeChatPdfRequest("export full chat as pdf"))
        assertTrue(GuruIntentRouter.isWholeChatPdfRequest("puri chat ka pdf do"))
        assertFalse(GuruIntentRouter.isWholeChatPdfRequest("iska pdf bana do"))

        assertTrue(GuruIntentRouter.isSlidesExportRequest("make google slides on photosynthesis"))
        assertTrue(GuruIntentRouter.isSlidesExportRequest("iska ppt banao"))
        assertTrue(GuruIntentRouter.isSlidesExportRequest("slides bana do"))
        assertFalse(GuruIntentRouter.isSlidesExportRequest("explain photosynthesis"))
    }

    @Test
    fun tavilyParserExtractsRasterImagesAndFiltersSvg() {
        val json = """
            {
              "results": [
                {"title": "Total internal reflection", "url": "https://en.wikipedia.org/wiki/Total_internal_reflection", "content": "Optical phenomenon."}
              ],
              "images": [
                {"url": "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a1/TIR.svg/800px-TIR.svg.png", "description": "TIR Ray Diagram"},
                {"url": "https://example.com/raw.svg", "description": "Skip raw svg"},
                "https://example.com/fiber.jpg"
              ]
            }
        """.trimIndent()
        val parsed = parseTavilyResults(json)
        assertEquals(1, parsed.sources.size)
        assertEquals(2, parsed.images.size)
        assertEquals("TIR Ray Diagram", parsed.images[0].title)
        assertTrue(parsed.images[0].imageUrl.endsWith(".png"))
        assertEquals("https://example.com/fiber.jpg", parsed.images[1].imageUrl)
    }

    @Test
    fun wikipediaAndCommonsParsersExtractOrderedThumbnails() {
        val wikiBody = """
            {
              "query": {
                "pages": {
                  "20": {"index": 2, "title": "Optical fiber", "fullurl": "https://en.wikipedia.org/wiki/Optical_fiber", "extract": "Flexible glass fiber.", "thumbnail": {"source": "https://upload.wikimedia.org/fiber.jpg"}},
                  "10": {"index": 1, "title": "Total internal reflection", "fullurl": "https://en.wikipedia.org/wiki/Total_internal_reflection", "extract": "Complete reflection.", "thumbnail": {"source": "https://upload.wikimedia.org/tir.png"}}
                }
              }
            }
        """.trimIndent()
        val (sources, images) = parseWikipediaSearchResponse(wikiBody, "en")
        assertEquals(2, sources.size)
        assertEquals("Total internal reflection", sources[0].title)
        assertEquals(2, images.size)
        assertEquals("https://upload.wikimedia.org/tir.png", images[0].imageUrl)

        val commonsBody = """
            {
              "query": {
                "pages": {
                  "1": {
                    "index": 1,
                    "title": "File:Refraction_diagram.svg",
                    "imageinfo": [{"thumburl": "https://upload.wikimedia.org/thumb/800px-Refraction.png", "descriptionurl": "https://commons.wikimedia.org/wiki/File:Refraction_diagram.svg", "mime": "image/svg+xml", "thumbwidth": 800}]
                  },
                  "2": {
                    "index": 2,
                    "title": "File:Tiny_icon.png",
                    "imageinfo": [{"thumburl": "https://upload.wikimedia.org/icon.png", "mime": "image/png", "thumbwidth": 48}]
                  }
                }
              }
            }
        """.trimIndent()
        val commons = parseWikimediaCommonsImages(commonsBody)
        assertEquals(1, commons.size)
        assertEquals("Refraction diagram", commons[0].title)
    }

    @Test
    fun slidesGeneratorProducesValidOpenXmlPptxZip() {
        val md = """
            ## Definition & Principle
            Total internal reflection happens when angle > critical angle.
            - Denser to rarer medium
            - Incidence angle i > C

            ## Applications
            1. Optical fibers & internet
            2. Sparkling of diamond
        """.trimIndent()
        val specs = GuruSlidesGenerator.buildSlideSpecs("Total Internal Reflection <Optics>", md)
        assertTrue(specs.size >= 3) // Title + 2 content slides

        val tmp = File.createTempFile("smartfocus_test_", ".pptx")
        try {
            GuruSlidesGenerator.writePptxZip(tmp, specs)
            assertTrue(tmp.length() > 1500)
            ZipFile(tmp).use { zip ->
                assertTrue(zip.getEntry("[Content_Types].xml") != null)
                assertTrue(zip.getEntry("ppt/presentation.xml") != null)
                assertTrue(zip.getEntry("ppt/slides/slide1.xml") != null)
                assertTrue(zip.getEntry("ppt/slides/slide2.xml") != null)
                val slide1 = zip.getInputStream(zip.getEntry("ppt/slides/slide1.xml")).bufferedReader().readText()
                assertTrue(slide1.contains("&lt;Optics&gt;"))
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun pkceS256MatchesRfc7636TestVector() {
        // RFC 7636 Appendix B canonical test vector
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expected = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expected, GoogleCloudConnector.computePkceS256Challenge(verifier))
    }

    @Test
    fun storageQuotaFormattingAndGoogleErrorParsing() {
        assertEquals("15.00 GB", GoogleCloudConnector.formatStorageGb(15L * 1024L * 1024L * 1024L))
        assertEquals("512 MB", GoogleCloudConnector.formatStorageGb(512L * 1024L * 1024L))
        assertEquals("—", GoogleCloudConnector.formatStorageGb(-1L))
        assertEquals(
            "Invalid grant",
            GoogleCloudConnector.parseGoogleApiError("""{"error":"invalid_grant","error_description":"Invalid grant"}""")
        )
    }

    @Test
    fun aiTutorStorageRoundTripsRichMediaFieldsAndLegacyJson() {
        val original = listOf(
            GuruChat(
                id = "c1",
                title = "TIR",
                updatedAt = 1700000000000L,
                messages = listOf(
                    GuruChatMessage(
                        text = "Explanation text",
                        isUser = false,
                        webImages = listOf(GuruWebImage("https://example.com/a.png", "Diagram", "https://example.com", "Wikipedia")),
                        webSources = listOf(GuruWebSource("TIR", "Snippet", "https://en.wikipedia.org/wiki/Total_internal_reflection")),
                        pdfFilePath = "/tmp/tir.pdf",
                        pdfTitle = "TIR.pdf",
                        slidesFilePath = "/tmp/tir.pptx",
                        isGeneratedImage = true,
                        imageEngineLabel = "Pollinations AI"
                    )
                )
            )
        )
        val json = AiTutorStorage.serializeChatsJson(original)
        val restored = AiTutorStorage.parseChatsJson(json)
        assertEquals(1, restored.size)
        val m = restored[0].messages[0]
        assertEquals(1, m.webImages.size)
        assertEquals("Wikipedia", m.webImages[0].sourceName)
        assertEquals(1, m.webSources.size)
        assertEquals("/tmp/tir.pdf", m.pdfFilePath)
        assertEquals("/tmp/tir.pptx", m.slidesFilePath)
        assertTrue(m.isGeneratedImage)
        assertEquals("Pollinations AI", m.imageEngineLabel)

        // Legacy v1.2 JSON without any new fields must still parse cleanly
        val legacy = """[{"id":"old","title":"Old","updatedAt":123,"messages":[{"text":"Hi","isUser":true}]}]"""
        val parsedLegacy = AiTutorStorage.parseChatsJson(legacy)
        assertEquals(1, parsedLegacy.size)
        assertTrue(parsedLegacy[0].messages[0].webImages.isEmpty())
        assertFalse(parsedLegacy[0].messages[0].isGeneratedImage)
    }

    @Test
    fun routeModeForcesApiOnlyAcrossAllLegacyPreferences() {
        // All legacy keyless/hybrid route modes migrate strictly to API_ONLY
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId(null))
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId("google_direct"))
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId("api_auto"))
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId("phone_ai"))
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId("api_only"))

        // Legacy enum parser remains stable for serialization compatibility
        assertEquals(AiPersonaStyle.SMART_TUTOR, AiPersonaStyle.fromId(null))
        assertEquals(AiPersonaStyle.SMART_TUTOR, AiPersonaStyle.fromId("auto_balanced"))
        assertEquals(AiPersonaStyle.SMART_TUTOR, AiPersonaStyle.fromId("smart_tutor"))
        assertEquals(AiPersonaStyle.GEMINI, AiPersonaStyle.fromId("gemini"))
        assertEquals(AiPersonaStyle.CHATGPT, AiPersonaStyle.fromId("chatgpt"))
        assertEquals(AiPersonaStyle.GOOGLE_DIRECT, AiPersonaStyle.fromId("google_direct"))
    }

    @Test
    fun directGoogleChatParsesRssOpenAiAndRelevanceFilteredDigestCleanly() {
        val sampleXml = """
            <rss><channel>
              <item>
                <title><![CDATA[ISRO Gaganyaan &amp; Orbital Update]]></title>
                <link>https://news.google.com/rss/articles/sample1</link>
                <description><![CDATA[<a href="https://example.com">Read</a> Latest crew test completed successfully.]]></description>
                <source>The Hindu</source>
              </item>
              <item>
                <title>Blocked Local Link</title>
                <link>javascript:alert(1)</link>
                <description>Should be filtered out</description>
              </item>
            </channel></rss>
        """.trimIndent()

        val parsed = DirectGoogleChatClient.parseGoogleNewsRssXml(sampleXml, maxItems = 4)
        assertEquals(1, parsed.size)
        assertEquals("ISRO Gaganyaan & Orbital Update", parsed[0].title)
        assertTrue(parsed[0].snippet.contains("Latest crew test completed"))
        assertFalse(parsed[0].snippet.contains("<a"))

        val aiJson = """{"choices":[{"message":{"role":"assistant","content":"Newton ka pehla niyam jadatva (inertia) batata hai."}}]}"""
        assertEquals(
            "Newton ka pehla niyam jadatva (inertia) batata hai.",
            DirectGoogleChatClient.parseOpenAiContent(aiJson)
        )
        assertEquals("Plain text reply", DirectGoogleChatClient.parseOpenAiContent("Plain text reply"))

        // Relevance filter MUST block unrelated Bollywood song/film dumps on casual Hinglish!
        val unrelatedSong = GuruWebSource(
            title = "Kya Kar Rahe Ho (Asha Bhosle song)",
            snippet = "A 1978 Hindi film song performed by Asha Bhosle from a Bollywood soundtrack.",
            url = "https://en.wikipedia.org/wiki/Asha_Bhosle"
        )
        assertTrue(
            DirectGoogleChatClient.filterRelevantSources("ky kar rahe ho", listOf(unrelatedSong)).isEmpty()
        )
        assertEquals("", DirectGoogleChatClient.buildGroundedWebDigest("ky kar rahe ho", listOf(unrelatedSong)))

        // Genuine study topic Wikipedia entry MUST pass relevance guard cleanly
        val wikiSrc = GuruWebSource(
            title = "Total internal reflection",
            snippet = "Total internal reflection is the complete reflection of a ray of light within a medium such as water or glass from the surrounding surfaces.",
            url = "https://en.wikipedia.org/wiki/Total_internal_reflection"
        )
        val digest = DirectGoogleChatClient.buildGroundedWebDigest(
            "total internal reflection",
            listOf(wikiSrc)
        )
        assertTrue(digest.contains("## Total internal reflection"))
        assertTrue(digest.contains("complete reflection of a ray of light"))
    }

    @Test
    fun adaptiveTokenBudgetMatchesPromptComplexity() {
        assertEquals(380, DirectGoogleChatClient.computeAdaptiveMaxTokens("ky kar rahe ho", isCasual = true, wantsPdf = false, wantsSlides = false))
        assertEquals(2_400, DirectGoogleChatClient.computeAdaptiveMaxTokens("explain Newton's first law", isCasual = false, wantsPdf = false, wantsSlides = false))
        assertEquals(7_200, DirectGoogleChatClient.computeAdaptiveMaxTokens("write a detailed 4000 word complete chapter guide on thermodynamics", isCasual = false, wantsPdf = false, wantsSlides = false))
        assertEquals(7_200, DirectGoogleChatClient.computeAdaptiveMaxTokens("organic chemistry notes", isCasual = false, wantsPdf = true, wantsSlides = false))
        assertTrue(GuruIntentRouter.wantsLongDetailedAnswer("Explain complete history of India in 3000 words"))
        assertFalse(GuruIntentRouter.wantsLongDetailedAnswer("What is the formula for water?"))
    }

    @Test
    fun privacyPolicyAndAiTutorNoticeDefaultFalseAndPersistOnceAccepted() {
        val prefs = InMemorySharedPreferences()
        assertFalse(AppConsentPrefs.isPrivacyPolicyAccepted(prefs))
        assertFalse(AppConsentPrefs.hasSeenAiTutorNotice(prefs))
        assertFalse(AppConsentPrefs.hasSeenAiTutorApiGuide(prefs))

        AppConsentPrefs.markPrivacyPolicyAccepted(prefs, acceptedAtMs = 1_765_000_000_000L)
        assertTrue(AppConsentPrefs.isPrivacyPolicyAccepted(prefs))
        assertFalse(AppConsentPrefs.hasSeenAiTutorNotice(prefs))
        assertFalse(AppConsentPrefs.hasSeenAiTutorApiGuide(prefs))

        AppConsentPrefs.markAiTutorNoticeSeen(prefs)
        assertTrue(AppConsentPrefs.hasSeenAiTutorNotice(prefs))
        assertFalse(AppConsentPrefs.hasSeenAiTutorApiGuide(prefs))

        AppConsentPrefs.markAiTutorApiGuideSeen(prefs)
        assertTrue(AppConsentPrefs.hasSeenAiTutorApiGuide(prefs))
    }

    @Test
    fun permissionsOnboardingChecksOverlayOnlyAndDefersAccessibilityToTimerStart() {
        val prefs = InMemorySharedPreferences()
        assertFalse(AppConsentPrefs.hasSeenPermissionsOnboarding(prefs))

        // Shows right after Privacy Policy ONLY when Display Over Other Apps is NOT granted
        assertTrue(
            AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = false,
                hasAccessibilityPermission = false
            )
        )
        assertTrue(
            AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = false,
                hasAccessibilityPermission = true
            )
        )

        // Skips automatically as soon as Overlay is granted — Accessibility is asked on Focus Timer Start!
        assertFalse(
            AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = true,
                hasAccessibilityPermission = false
            )
        )
        assertFalse(
            AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = true,
                hasAccessibilityPermission = true
            )
        )

        // Once user completes or skips the onboarding step, it stays persisted as seen
        AppConsentPrefs.markPermissionsOnboardingSeen(prefs)
        assertTrue(AppConsentPrefs.hasSeenPermissionsOnboarding(prefs))
        assertFalse(
            AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = false,
                hasAccessibilityPermission = false
            )
        )
    }

    @Test
    fun strictWebImageGateSkipsCasualAndGeneralChatButAllowsRealVisualTopics() {
        // Must NOT attach web images on everyday chat, greetings, general Q&A, coding, or math
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("hi"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("hello kaise ho bhai"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("what is your name"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("tum kaun ho"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("padhai me man nahi lag raha"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("write a python for loop"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("what is the meaning of integrity"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("who won yesterday cricket match"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("explain inflation in simple hindi"))
        // Even if LLM emits a spurious tag on casual/coding talk, strict gate blocks it
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("write an email to teacher", listOf("email")))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("kaise ho yaar", listOf("friends")))
        // Explicit negation always blocks images
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("explain photosynthesis bina photo"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("human heart explain no image"))

        // MUST attach when user explicitly asks for photo/diagram OR asks a concrete textbook visual topic
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("Taj Mahal ki photo dikhao"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("show me a diagram of an engine"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("purn antarik parvartan samjhao"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("photosynthesis kya hai"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("explain human heart anatomy"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("solar system explain karo"))
    }

    @Test
    fun casualChatSkipsAutoWebSearchAndUsesGeminiOrChatGptPersonaFallback() {
        assertTrue(GuruIntentRouter.isCasualConversation("hello kaise ho"))
        assertTrue(GuruIntentRouter.isCasualConversation("tum kaun ho"))
        assertTrue(GuruIntentRouter.isCasualConversation("padhai me man nahi lag raha"))
        assertTrue(GuruIntentRouter.isCasualConversation("ek joke sunao"))
        assertTrue(GuruIntentRouter.isCasualConversation("thank you so much"))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("hello kaise ho bhai", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("tum kaun ho", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("padhai me man nahi lag raha", false, false))

        // Factual / study queries MUST still auto-search
        assertFalse(GuruIntentRouter.isCasualConversation("latest ISRO Chandrayaan mission updates"))
        assertTrue(GuruIntentRouter.shouldAutoWebSearch("latest ISRO Chandrayaan mission updates", false, false))

        // Hinglish shorthand chitchat MUST be treated as casual (never triggers unrelated song/wiki dump!)
        assertTrue(GuruIntentRouter.isCasualConversation("ky kar rahe ho"))
        assertTrue(GuruIntentRouter.isCasualConversation("kkrh bhai"))
        assertTrue(GuruIntentRouter.isCasualConversation("khana khaya ky"))
        assertTrue(GuruIntentRouter.isCasualConversation("hm thik h tm btao"))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("ky kar rahe ho", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("kkrh", false, false))

        // Warm language-matched persona fallback replies
        val kkrhReply = DirectGoogleChatClient.buildCasualPersonaFallbackReply("ky kar rahe ho", AiPersonaStyle.GEMINI)
        assertTrue(kkrhReply.contains("free hoon") || kkrhReply.contains("ready hoon") || kkrhReply.contains("kya kar rahe ho"))
        assertFalse(kkrhReply.contains("Asha Bhosle"))
        val hinglishReply = DirectGoogleChatClient.buildCasualPersonaFallbackReply("kaise ho bhai?", AiPersonaStyle.SMART_TUTOR)
        assertTrue(hinglishReply.isNotBlank())
        val hindiReply = DirectGoogleChatClient.buildCasualPersonaFallbackReply("नमस्ते कैसे हो?", AiPersonaStyle.CHATGPT)
        assertTrue(hindiReply.contains("बढ़िया"))
    }

    @Test
    fun sanitizeAiReplyStripsThinkBlocksSponsorsAndRejectsErrorOrDeprecationPages() {
        val withThink = "<think>internal chain of thought</think>\nNewton's first law explains inertia."
        assertEquals("Newton's first law explains inertia.", DirectGoogleChatClient.sanitizeAiReply(withThink))
        val withSponsor = "Newton's first law explains inertia.\n---\n**Support Pollinations.AI:** donate here"
        assertEquals("Newton's first law explains inertia.", DirectGoogleChatClient.sanitizeAiReply(withSponsor))
        assertEquals(null, DirectGoogleChatClient.sanitizeAiReply("<!DOCTYPE html><html>502 Bad Gateway</html>"))
        assertEquals(null, DirectGoogleChatClient.sanitizeAiReply("IMPORTANT NOTICE: The legacy text endpoint is deprecated. Please migrate to enter.pollinations.ai"))
        assertEquals(null, DirectGoogleChatClient.sanitizeAiReply("{\"error\":\"Unauthorized: missing api key\"}"))
        assertEquals(null, DirectGoogleChatClient.sanitizeAiReply("   "))
    }

    @Test
    fun multiImageMessagePreservesAllPathsInStorageAndBackwardsCompat() {
        val singleLegacy = GuruChatMessage(
            text = "Explain page 1",
            isUser = true,
            imagePath = "/tmp/p1.jpg",
            imageMimeType = "image/jpeg"
        )
        assertEquals(listOf("/tmp/p1.jpg"), singleLegacy.allImagePaths)

        val multi = GuruChatMessage(
            text = "Compare all 3 pages",
            isUser = true,
            imagePath = "/tmp/p1.jpg",
            imageMimeType = "image/jpeg",
            imagePaths = listOf("/tmp/p1.jpg", "/tmp/p2.jpg", "/tmp/p3.jpg", "/tmp/p2.jpg")
        )
        assertEquals(listOf("/tmp/p1.jpg", "/tmp/p2.jpg", "/tmp/p3.jpg"), multi.allImagePaths)

        val chat = GuruChat(
            id = "c-multi",
            title = "3 Photos Question",
            updatedAt = 1_765_000_000_000L,
            messages = listOf(singleLegacy, multi)
        )
        val raw = AiTutorStorage.serializeChatsJson(listOf(chat))
        val restored = AiTutorStorage.parseChatsJson(raw)
        assertEquals(1, restored.size)
        val restoredMsgs = restored.first().messages
        assertEquals(2, restoredMsgs.size)
        // Legacy single image stays exact-equal (imagePaths stays emptyList())
        assertEquals(singleLegacy, restoredMsgs[0])
        assertEquals(listOf("/tmp/p1.jpg"), restoredMsgs[0].allImagePaths)
        // Multi-image message preserves all 3 deduplicated paths in order
        assertEquals("/tmp/p1.jpg", restoredMsgs[1].imagePath)
        assertEquals(listOf("/tmp/p1.jpg", "/tmp/p2.jpg", "/tmp/p3.jpg"), restoredMsgs[1].allImagePaths)
    }

    @Test
    fun multiImageVisionPayloadsIncludeEveryAttachedImageForGeminiAndOpenAi() {
        val f1 = File.createTempFile("guru_test_img1_", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val f2 = File.createTempFile("guru_test_img2_", ".jpg").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }
        val f3 = File.createTempFile("guru_test_img3_", ".jpg").apply { writeBytes(byteArrayOf(9, 10, 11, 12)) }
        try {
            val msg = GuruChatMessage(
                text = "Solve all three notes",
                isUser = true,
                imagePath = f1.absolutePath,
                imageMimeType = "image/jpeg",
                imagePaths = listOf(f1.absolutePath, f2.absolutePath, f3.absolutePath)
            )
            val geminiJson = buildGeminiRequest("Be helpful", listOf(msg), emptyMap())
            val geminiParts = geminiJson.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
            var inlineCount = 0
            for (i in 0 until geminiParts.length()) {
                if (geminiParts.getJSONObject(i).has("inlineData")) inlineCount++
            }
            assertEquals(3, inlineCount)

            val openAiJson = buildOpenAiRequest("gpt-4o-mini", "Be helpful", listOf(msg), emptyMap())
            val openAiParts = openAiJson.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
            var imageUrlCount = 0
            for (i in 0 until openAiParts.length()) {
                if (openAiParts.getJSONObject(i).optString("type") == "image_url") imageUrlCount++
            }
            assertEquals(3, imageUrlCount)
        } finally {
            f1.delete()
            f2.delete()
            f3.delete()
        }
    }

    @Test
    fun studyVideoIntentPlatformDetectionParsersAndStorageRoundTripWork() {
        // 1. Video request intent detection
        assertTrue(GuruIntentRouter.isStudyVideoRequest("Electrostatics one shot video link do"))
        assertTrue(GuruIntentRouter.isStudyVideoRequest("best youtube lecture for organic chemistry"))
        assertTrue(GuruIntentRouter.isStudyVideoRequest("thermodynamics ka one-shot video kaha milega"))
        assertFalse(GuruIntentRouter.isStudyVideoRequest("what is the SI unit of force"))

        // 2. Video platform detection ("where available")
        assertEquals("YouTube", detectVideoPlatform("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("YouTube", detectVideoPlatform("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("Khan Academy", detectVideoPlatform("https://www.khanacademy.org/science/physics/forces"))
        assertEquals("Physics Wallah (PW)", detectVideoPlatform("https://www.pw.live/physics/electrostatics"))
        assertEquals("NPTEL / SWAYAM", detectVideoPlatform("https://nptel.ac.in/courses/115101001"))
        assertEquals("MIT OpenCourseWare", detectVideoPlatform("https://ocw.mit.edu/courses/18-01sc"))
        assertEquals("dQw4w9WgXcQ", extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s"))
        assertEquals("dQw4w9WgXcQ", extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ"))

        // 3. YouTube search HTML parser extracts videoId, title, channel, duration
        val ytHtml = """
            "videoRenderer":{"videoId":"AbCdEf12345","title":{"runs":[{"text":"Electrostatics One Shot Class 12"}]},"longBylineText":{"runs":[{"text":"Physics Wallah"}]},"lengthText":{"simpleText":"2:14:30"}}
        """.trimIndent()
        val parsedYt = parseYouTubeSearchHtml(ytHtml, maxResults = 3)
        assertEquals(1, parsedYt.size)
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345", parsedYt[0].url)
        assertEquals("YouTube", parsedYt[0].platform)
        assertEquals("Electrostatics One Shot Class 12", parsedYt[0].title)
        assertEquals("Physics Wallah", parsedYt[0].channelOrHost)
        assertEquals("2:14:30", parsedYt[0].durationOrMeta)

        // 4. Prompt context lists exact hosting platform & link
        val ctx = buildVideoPromptContext(parsedYt)
        assertTrue(ctx.contains("Platform: YouTube"))
        assertTrue(ctx.contains("https://www.youtube.com/watch?v=AbCdEf12345"))

        // 5. AiTutorStorage round-trip serialization preserves webVideos cleanly
        val chat = GuruChat(
            id = "vid_chat_1",
            title = "Electrostatics One Shot",
            updatedAt = 1_765_000_000_000L,
            messages = listOf(
                GuruChatMessage(text = "Electrostatics one shot video do", isUser = true),
                GuruChatMessage(
                    text = "Here is a top one-shot lecture on YouTube.",
                    isUser = false,
                    webVideos = parsedYt
                )
            )
        )
        val encoded = AiTutorStorage.serializeChatsJson(listOf(chat))
        val decoded = AiTutorStorage.parseChatsJson(encoded)
        assertEquals(1, decoded.size)
        val restoredVids = decoded[0].messages[1].webVideos
        assertEquals(1, restoredVids.size)
        assertEquals("YouTube", restoredVids[0].platform)
        assertEquals("Physics Wallah", restoredVids[0].channelOrHost)
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345", restoredVids[0].url)
    }

    @Test
    fun sseParsersAndNewFreeProviderPresetsWorkCorrectly() {
        val openAiLine = """{"choices":[{"delta":{"content":"Newton's "}}]}"""
        assertEquals("Newton's ", parseOpenAiSseDelta(openAiLine))
        assertEquals(null, parseOpenAiSseDelta("[DONE]"))
        assertEquals(null, parseOpenAiSseDelta("""{"choices":[{"delta":{}}]}"""))

        val geminiLine = """{"candidates":[{"content":{"parts":[{"text":"Second law: F = ma"}]}}]}"""
        assertEquals("Second law: F = ma", parseGeminiSseChunk(geminiLine))
        assertEquals(null, parseGeminiSseChunk(""))

        val ids = GURU_PROVIDERS.map { it.id }
        assertTrue("cloudflare" in ids)
        assertFalse("zai" in ids)
        assertTrue("nvidia" !in ids)
        assertTrue("cerebras" !in ids)
        assertTrue("mistral" !in ids)
        val openRouter = GURU_PROVIDERS.first { it.id == "openrouter" }
        assertTrue(openRouter.defaultModel.endsWith(":free"))

        val cfFromId = resolveCloudflareWorkersAiUrl("0123456789abcdef0123456789abcdef")
        assertTrue(cfFromId.isSuccess)
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/0123456789abcdef0123456789abcdef/ai/v1/chat/completions",
            cfFromId.getOrThrow()
        )
        assertTrue(resolveCloudflareWorkersAiUrl("YOUR_ACCOUNT_ID").isFailure)
        assertTrue(resolveCloudflareWorkersAiUrl("http://evil.com/v1").isFailure)
    }

    @Test
    fun routineTimeParserBackupRoundTripAndStudyDeckParserWork() {
        assertEquals(7 to 30, RoutineTaskAlarmReceiver.parseTaskStartTime("07:30 AM"))
        assertEquals(18 to 45, RoutineTaskAlarmReceiver.parseTaskStartTime("6:45 PM - 7:30 PM"))
        assertEquals(0 to 15, RoutineTaskAlarmReceiver.parseTaskStartTime("12:15 AM"))
        assertEquals(21 to 0, RoutineTaskAlarmReceiver.parseTaskStartTime("21:00"))
        assertEquals(null, RoutineTaskAlarmReceiver.parseTaskStartTime(""))

        val chat = GuruChat(
            id = "c-pin-1",
            title = "Optics Notes",
            updatedAt = 1_750_000_000_000L,
            messages = listOf(GuruChatMessage(text = "Snell's law", isUser = true)),
            isPinned = true,
            subjectTag = "Physics"
        )
        val task = RoutineTask(
            id = "t-1",
            section = "Morning",
            title = "Physics PYQs",
            done = false,
            timeLabel = "06:30 AM",
            durationMinutes = 45,
            reminderEnabled = true
        )
        val backupJson = SmartFocusLocalBackup.buildBackupJson(listOf(chat), listOf(task))
        assertFalse(backupJson.contains("AIza"))
        val parsed = SmartFocusLocalBackup.parseBackupJson(backupJson).getOrThrow()
        assertEquals(1, parsed.chats.size)
        assertTrue(parsed.chats[0].isPinned)
        assertEquals("Physics", parsed.chats[0].subjectTag)
        assertEquals(1, parsed.routineTasks.size)
        assertTrue(parsed.routineTasks[0].reminderEnabled)
        assertEquals(45, parsed.routineTasks[0].durationMinutes)

        val studyMd = """
            1. What is the SI unit of force?
            A) Joule
            B) Newton
            C) Watt
            D) Pascal
            Answer: B

            - **Inertia**: The tendency of a body to resist changes in its state of motion.
            - **Momentum**: Product of mass and velocity (p = mv).
        """.trimIndent()
        val mcqs = GuruStudyDeckParser.parseMcqs(studyMd)
        assertEquals(1, mcqs.size)
        assertEquals(1, mcqs[0].correctIndex)
        val cards = GuruStudyDeckParser.parseFlashcards(studyMd)
        assertTrue(cards.size >= 2)
    }

    @Test
    fun scannedPdfHeuristicAndWeeklyStudyReportWork() {
        assertTrue(isLikelyScannedPdfText("", 1))
        assertTrue(isLikelyScannedPdfText("   12  ", 3))
        assertFalse(isLikelyScannedPdfText("Newton's laws of motion describe the physical relationship between force and acceleration across inertial reference frames in classical mechanics.", 1))

        val now = 1_796_460_000_000L
        val logs = listOf(
            FocusSessionRecord(minutes = 45, status = "Completed", timestamp = now - 60_000L, blockedAppsCount = 3, blockedAttempts = 2),
            FocusSessionRecord(minutes = 30, status = "Completed", timestamp = now - 86_400_000L, blockedAppsCount = 2, blockedAttempts = 1),
            FocusSessionRecord(minutes = 90, status = "Completed", timestamp = now - 10 * 86_400_000L, blockedAppsCount = 2, blockedAttempts = 4)
        )
        val report = computeWeeklyStudyReport(logs, nowMs = now)
        assertEquals(7, report.days.size)
        assertEquals(75, report.totalMinutes)
        assertEquals(2, report.activeDaysCount)
        assertEquals(3, report.totalBlockedAttempts)
        assertEquals(45, report.bestDayMinutes)
    }

    @Test
    fun routineTaskGhostAlarmGuardBlocksDeletedAndDisabledTasks() {
        assertFalse(RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(null))
        val disabled = RoutineTask(
            section = "Morning",
            title = "Physics",
            done = false,
            timeLabel = "07:00 AM",
            durationMinutes = 45,
            reminderEnabled = false
        )
        assertFalse(RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(disabled))
        assertTrue(RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(disabled.copy(reminderEnabled = true)))
    }

    @Test
    fun datedOneShotTaskRemindersDeliverOnlyOnTheirOwnDay() {
        val base = RoutineTask(
            section = "Morning",
            title = "Exam revision",
            done = false,
            timeLabel = "07:00 AM",
            durationMinutes = 45,
            reminderEnabled = true
        )
        // On its own day → fires
        assertTrue(
            RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(base.copy(dateKey = LocalDate.now().toString()))
        )
        // Past day → one-shot, never fires (no daily rollover for dated tasks)
        assertFalse(
            RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(base.copy(dateKey = LocalDate.now().minusDays(1).toString()))
        )
        // Future day → not yet, waits for that date
        assertFalse(
            RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(base.copy(dateKey = LocalDate.now().plusDays(1).toString()))
        )
        // Undated daily task → fires every day (legacy behaviour preserved)
        assertTrue(RoutineTaskAlarmReceiver.shouldDeliverTaskReminder(base))
    }

    @Test
    fun pencilSketchRequestsRouteToDrawingNotStockPhotos() {
        assertTrue(GuruIntentRouter.isPencilSketchRequest("human body ka pencil sketch banao"))
        assertTrue(GuruIntentRouter.isPencilSketchRequest("neuron hand-drawn sketch banao"))
        assertTrue(GuruIntentRouter.isPencilSketchRequest("digestive system ka sketch kaise banaye"))
        assertFalse(GuruIntentRouter.isPencilSketchRequest("which pencil should I buy"))
        assertFalse(GuruIntentRouter.isPencilSketchRequest("Make sketch notes on photosynthesis"))

        // Pencil requests count as explicit generation requests…
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("human heart ka pencil sketch banao"))
        // …but are never satisfied with a fetched colourful stock/NCERT web photo…
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("human heart ka pencil sketch banao"))
        // …and don't need web grounding either — the drawing is rendered on device.
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("human heart ka pencil sketch banao", false, false))
    }

    @Test
    fun weeklyStudyReportHandlesEmptyLogsWithoutNullCrash() {
        val report = computeWeeklyStudyReport(emptyList(), nowMs = 1_796_460_000_000L)
        assertEquals(7, report.days.size)
        assertEquals(0, report.totalMinutes)
        assertEquals("—", report.bestDayLabel)
    }

    @Test
    fun localBackupRoundTripPreservesRoutineTaskReminderFlag() {
        val task = RoutineTask(
            id = "rt-alarm-1",
            section = "Evening",
            title = "Organic Chemistry",
            done = false,
            timeLabel = "06:30 PM",
            durationMinutes = 50,
            reminderEnabled = true
        )
        val json = SmartFocusLocalBackup.buildBackupJson(chats = emptyList(), routineTasks = listOf(task))
        val parsed = SmartFocusLocalBackup.parseBackupJson(json).getOrThrow()
        assertEquals(1, parsed.routineTasks.size)
        assertEquals("rt-alarm-1", parsed.routineTasks[0].id)
        assertTrue(parsed.routineTasks[0].reminderEnabled)
    }

    @Test
    fun apiImageGeneratorAutoDetectsDedicatedKeysAndCapabilities() {
        val hf = GuruApiImageGenerator.parseDedicatedImageApiConfig("hf_abc1234567890", "")
        assertEquals(DedicatedImageProvider.HUGGINGFACE, hf?.provider)
        assertTrue(hf?.isComplete == true)

        val poll = GuruApiImageGenerator.parseDedicatedImageApiConfig("sk_poll_test_key_99", "")
        assertEquals(DedicatedImageProvider.POLLINATIONS, poll?.provider)
        assertTrue(poll?.isComplete == true)

        val cfCombined = GuruApiImageGenerator.parseDedicatedImageApiConfig("0123456789abcdef0123456789abcdef:cf_secret_tok", "")
        assertEquals(DedicatedImageProvider.CLOUDFLARE, cfCombined?.provider)
        assertEquals("0123456789abcdef0123456789abcdef", cfCombined?.accountId)
        assertEquals("cf_secret_tok", cfCombined?.token)
        assertTrue(cfCombined?.isComplete == true)

        val cfMissingAcc = GuruApiImageGenerator.parseDedicatedImageApiConfig("cf_secret_only_token", "")
        assertEquals(DedicatedImageProvider.CLOUDFLARE, cfMissingAcc?.provider)
        assertTrue(cfMissingAcc?.needsAccountId == true)
        assertFalse(cfMissingAcc?.isComplete == true)

        val cfWithAcc = GuruApiImageGenerator.parseDedicatedImageApiConfig("cf_secret_only_token", "0123456789abcdef0123456789abcdef")
        assertTrue(cfWithAcc?.isComplete == true)

        // Strict API-key capability check: zero keyless fallback
        assertFalse(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", emptyMap(), ""))
        assertFalse(GuruApiImageGenerator.hasAnyImageCapableApiKey("cf_only", "", mapOf("groq" to "gsk_123"), ""))
        assertFalse(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", mapOf("cloudflare" to "cf_tok"), ""))
        assertTrue(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", mapOf("cloudflare" to "cf_tok"), "acc123"))
        assertTrue(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", mapOf("gemini" to "AIza_test"), ""))
        assertTrue(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", mapOf("openai" to "sk-test"), ""))
        assertTrue(GuruApiImageGenerator.hasAnyImageCapableApiKey("", "", mapOf("openrouter" to "sk-or-test"), ""))
        assertTrue(GuruApiImageGenerator.hasAnyImageCapableApiKey("hf_test123", "", emptyMap(), ""))
    }

    @Test
    fun apiImageGeneratorParsesGeminiInlineImageAndOpenRouterCatalog() {
        val geminiJson = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    { "text": "Here is a clean solar system poster." },
                    { "inlineData": { "mimeType": "image/png", "data": "iVBORw0KGgoAAAANSUhEUg==" } }
                  ]
                }
              }]
            }
        """.trimIndent()
        val parsed = GuruApiImageGenerator.extractGeminiImageBase64(geminiJson)
        assertEquals("iVBORw0KGgoAAAANSUhEUg==", parsed?.first)
        assertEquals("Here is a clean solar system poster.", parsed?.second)
        assertEquals(null, GuruApiImageGenerator.extractGeminiImageBase64("""{"candidates":[]}"""))

        val orJson = """
            {
              "data": [
                { "id": "openai/gpt-image-2", "pricing": { "image": "0.04" } },
                { "id": "black-forest-labs/flux-schnell:free", "pricing": { "image": "0" } },
                { "id": "google/gemini-nano-banana-2.1", "pricing": { "image": "0.02" } }
              ]
            }
        """.trimIndent()
        val models = GuruApiImageGenerator.parseOpenRouterImageModels(orJson)
        assertTrue(models.isNotEmpty())
        assertEquals("black-forest-labs/flux-schnell:free", models.first())
        assertTrue(GuruApiImageGenerator.parseOpenRouterImageModels("not json").isEmpty())
    }

    @Test
    fun studyImagePolicyAllowsAcademicSubjectsAndBlocksNonStudyPrompts() {
        // Allowed academic prompts across Biology, Physics, Chemistry, Maths, History, Geography, CS, Economics
        val stomata = GuruStudyImagePolicy.evaluateStudyPrompt("stomata ki image generate karo")
        assertTrue(stomata.allowed)
        assertEquals("Biology", stomata.subject)
        assertEquals(StudyVisualKind.LABELED_DIAGRAM, stomata.kind)

        val ray = GuruStudyImagePolicy.evaluateStudyPrompt("concave mirror ka ray diagram banao beyond C")
        assertTrue(ray.allowed)
        assertEquals("Physics", ray.subject)
        assertEquals(StudyVisualKind.OPTICS_RAY, ray.kind)

        val mathEq = GuruStudyImagePolicy.evaluateStudyPrompt("maths ke is equation ka graph banao y = x^2 - 4x + 3")
        assertTrue(mathEq.allowed)
        assertEquals("Mathematics", mathEq.subject)
        assertEquals(StudyVisualKind.MATH_GRAPH, mathEq.kind)

        val chem = GuruStudyImagePolicy.evaluateStudyPrompt("structure of atom ka diagram banao")
        assertTrue(chem.allowed)
        assertEquals("Chemistry", chem.subject)
        assertEquals(StudyVisualKind.LABELED_DIAGRAM, chem.kind)

        val hist = GuruStudyImagePolicy.evaluateStudyPrompt("revolt of 1857 timeline banao")
        assertTrue(hist.allowed)
        assertEquals("History", hist.subject)
        assertEquals(StudyVisualKind.TIMELINE, hist.kind)

        val geo = GuruStudyImagePolicy.evaluateStudyPrompt("water cycle diagram banao")
        assertTrue(geo.allowed)
        assertEquals("Geography", geo.subject)

        val cs = GuruStudyImagePolicy.evaluateStudyPrompt("binary search flowchart banao")
        assertTrue(cs.allowed)
        assertEquals("Computer Science", cs.subject)
        assertEquals(StudyVisualKind.FLOWCHART, cs.kind)

        val econ = GuruStudyImagePolicy.evaluateStudyPrompt("demand and supply curve graph banao")
        assertTrue(econ.allowed)
        assertEquals("Economics", econ.subject)
        assertEquals(StudyVisualKind.MATH_GRAPH, econ.kind)

        // Non-study prompts MUST be strictly blocked without wasting API credits
        listOf(
            "cute cat wallpaper banao",
            "lamborghini sports car ki photo banao",
            "anime girl portrait generate karo",
            "gaming logo for my bgmi channel",
            "boyfriend girlfriend romantic photo banao",
            "iron man superhero poster banao",
            "good morning image with aesthetic beach"
        ).forEach { blocked ->
            val dec = GuruStudyImagePolicy.evaluateStudyPrompt(blocked)
            assertFalse("Should block non-study prompt: $blocked", dec.allowed)
            assertFalse("Should immediately block without LLM: $blocked", dec.needsLlmCheck)
        }

        // Hindi / Hinglish ray diagrams & graphs trigger explicit image generation cleanly
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("concave mirror ka ray diagram banao"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("convex lens ray diagram banao jab object F aur 2F ke beech ho"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("graph banao y = x^2 - 4x + 3"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("plot y = sin(x)"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("stomata ki image generate karo"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("convex mirror image formation"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("how to draw stomata diagram"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("explain stomata"))
    }

    @Test
    fun studyDiagramDimensionsAndPromptsEnforce720pAndLabelRules() {
        assertEquals(720, MAX_STUDY_IMAGE_DIM_PX)
        val (sqW, sqH) = GuruStudyImagePolicy.computeStudyTargetDimensions(1024, 1024)
        assertEquals(720, sqW)
        assertEquals(720, sqH)

        val (hdW, hdH) = GuruStudyImagePolicy.computeStudyTargetDimensions(1920, 1080)
        assertTrue(hdW <= 720 && hdH <= 720)
        assertEquals(720, hdW)
        assertEquals(405, hdH)

        val (smW, smH) = GuruStudyImagePolicy.computeStudyTargetDimensions(640, 480)
        assertEquals(640, smW)
        assertEquals(480, smH)

        // Labeled diagram prompt includes flat 2D textbook rules, straight pointer lines & quoted exact parts
        val stDec = GuruStudyImagePolicy.evaluateStudyPrompt("stomata ki image generate karo")
        val stBp = GuruStudyImagePolicy.buildFallbackBlueprint(stDec, "stomata ki image generate karo")
        assertTrue(stBp.parts.any { it.name.contains("Guard", ignoreCase = true) })
        assertTrue(stBp.parts.any { it.name.contains("Stomatal Pore", ignoreCase = true) })
        val stPrompt = GuruStudyImagePolicy.composeImageApiPrompt(stBp, compactLabels = true)
        assertTrue(stPrompt.contains("NOT photorealistic"))
        assertTrue(stPrompt.contains("pointer lines"))
        assertTrue(stPrompt.contains("\"GUARD CELLS\""))

        // Math graph prompt forbids extra part-name clutter & focuses strictly on axes, numbers & equation
        val gDec = GuruStudyImagePolicy.evaluateStudyPrompt("graph banao y = 2x + 3")
        val gBp = GuruStudyImagePolicy.buildFallbackBlueprint(gDec, "graph banao y = 2x + 3")
        val gPrompt = GuruStudyImagePolicy.composeImageApiPrompt(gBp)
        assertTrue(gPrompt.contains("ONLY axes, numbers, and the equation"))
        assertFalse(gBp.needsLabels)

        // LLM JSON blueprint parser strips <think> blocks & code fences and respects educational=false
        val blockedJson = """<think>thinking...</think>```json
            {"educational": false, "reason": "Entertainment movie poster is not study material."}
            ```"""
        val parsedBlocked = GuruStudyImagePolicy.parseBlueprintJson(blockedJson, stDec)
        assertFalse(parsedBlocked?.allowed ?: true)
    }

    @Test
    fun mathExprParserEvaluatesImplicitMulUnicodeAndIntersections() {
        assertEquals(11.0, MathExprParser.eval("2x^2 + 3", x = 2.0), 1e-6)
        assertEquals(0.0, MathExprParser.eval("x² − 4x + 3", x = 1.0), 1e-6)
        assertEquals(0.0, MathExprParser.eval("x² − 4x + 3", x = 3.0), 1e-6)
        assertEquals(-1.0, MathExprParser.eval("x^2 - 4x + 3", x = 2.0), 1e-6)
        assertEquals(3.0, MathExprParser.eval("|x - 5|", x = 2.0), 1e-6)
        assertEquals(4.0, MathExprParser.eval("√(16)"), 1e-6)
        assertEquals(0.0, MathExprParser.eval("sin(pi)"), 1e-6)

        val quadEqs = MathExprParser.extractEquations("maths ke is equation ka graph banao y = x^2 - 4x + 3")
        assertEquals(1, quadEqs.size)
        val q = quadEqs.first() as ParsedMathEquation.ExplicitY
        val roots = MathExprParser.findRoots(q.expr, -5.0, 8.0)
        assertEquals(listOf(1.0, 3.0), roots)
        val extrema = MathExprParser.findExtrema(q.expr, -5.0, 8.0)
        assertEquals(1, extrema.size)
        assertEquals(2.0, extrema[0].first, 1e-2)
        assertEquals(-1.0, extrema[0].second, 1e-2)

        // Two linear equations + exact intersection (2, 1)
        val linEqs = MathExprParser.extractEquations("plot 2x + y = 5 and x - y = 1")
        assertEquals(2, linEqs.size)
        val hits = MathExprParser.findIntersections(
            (linEqs[0] as ParsedMathEquation.ExplicitY).expr,
            (linEqs[1] as ParsedMathEquation.ExplicitY).expr,
            -5.0, 5.0
        )
        assertEquals(1, hits.size)
        assertEquals(2.0, hits[0].first, 1e-2)
        assertEquals(1.0, hits[0].second, 1e-2)

        // Implicit circle equation
        val circleEqs = MathExprParser.extractEquations("x^2 + y^2 = 25 ka graph banao")
        assertEquals(1, circleEqs.size)
        assertTrue(circleEqs[0] is ParsedMathEquation.ImplicitXY)

        // Trig detection
        val trigEqs = MathExprParser.extractEquations("y = sin(x) ka graph")
        assertEquals(1, trigEqs.size)
        assertTrue((trigEqs[0] as ParsedMathEquation.ExplicitY).usesTrig)
    }

    @Test
    fun opticsRaySpecParserComputesRealMirrorAndLensFormulas() {
        val cmBeyond = OpticsRaySpecParser.parse("concave mirror ka ray diagram banao object beyond C")!!
        assertEquals(OpticsElementType.CONCAVE_MIRROR, cmBeyond.element)
        assertEquals(OpticsObjectPosition.BEYOND_C, cmBeyond.position)
        assertTrue(cmBeyond.imageDistUnits!! in -2.0..-1.0) // Real image strictly between F (-1) & C (-2)
        assertTrue(cmBeyond.magnification!! < 0.0 && kotlin.math.abs(cmBeyond.magnification!!) < 1.0)

        val cmVirtual = OpticsRaySpecParser.parse("concave mirror ray diagram between F and P")!!
        assertTrue(cmVirtual.imageDistUnits!! > 0.0) // Virtual behind mirror
        assertTrue(cmVirtual.magnification!! > 1.0)  // Erect & enlarged

        val clHinglish = OpticsRaySpecParser.parse("convex lens ka ray diagram jab object F aur 2F ke beech ho")!!
        assertEquals(OpticsElementType.CONVEX_LENS, clHinglish.element)
        assertEquals(OpticsObjectPosition.BETWEEN_C_AND_F, clHinglish.position)
        assertTrue(clHinglish.imageDistUnits!! > 2.0) // Beyond 2F2

        val atF = OpticsRaySpecParser.parse("convex lens ray diagram at focus")!!
        assertEquals(null, atF.imageDistUnits) // Parallel rays to infinity

        val prism = OpticsRaySpecParser.parse("prism dispersion ray diagram banao")!!
        assertEquals(OpticsElementType.GLASS_PRISM, prism.element)

        val slab = OpticsRaySpecParser.parse("glass slab refraction diagram banao")!!
        assertEquals(OpticsElementType.GLASS_SLAB, slab.element)
    }
}
