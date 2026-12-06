package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class GuruNewFeaturesTest {

    @Test
    fun imageGenIntentOnlyTriggersOnExplicitCreation() {
        // Explicit generation requests -> TRUE
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("generate an image of a calm study desk"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("/imagine neon library in rain"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ek sunset ki photo banao"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("image bana do mountain ki"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("draw a sketch of an atom"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("एक सुंदर तस्वीर बनाओ"))

        // Concept explanations & real photo requests -> MUST BE FALSE
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("purn antarik parvartan ko samjhaao"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("total internal reflection ka photo dikhao"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("show me a diagram of human heart"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("photosynthesis kya hota hai explain karo"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("image generate na karo sirf photo dikhao"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("do not generate an image, explain refraction"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("तस्वीर मत बनाओ सिर्फ समझाओ"))

        // Natural English / Hinglish / Hindi phrasings (no manual toggle required!)
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("draw a cute cat"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("hey can you paint a mountain lake at sunrise"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("generate a realistic futuristic city photo"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("make me a cool gaming logo"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ek sher ka phto bna do"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("bna do ek sunset ki photo"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ek mountain wallpaper chahiye"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("एक सुंदर पहाड़ और झील की फोटो बना दीजिए"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("बना दो एक शेर की तस्वीर"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("मुझे एक गेमिंग लोगो चाहिए"))
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("/draw neon cyber owl"))

        // Regional Indian & global languages (Layer 1 instant detection)
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("एक सुंदर डोंगराचे चित्र बनवा")) // Marathi
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("একটি বিড়ালের ছবি বানাও")) // Bengali
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("એક બિલાડીનો ફોટો બનાવો")) // Gujarati
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ਇੱਕ ਬਿੱਲੀ ਦੀ ਫੋਟੋ ਬਣਾਓ")) // Punjabi
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ஒரு பூனையின் படம் உருவாக்கு")) // Tamil
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ఒక పిల్లి చిత్రం తయారు చేయి")) // Telugu
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("ایک بلی کی تصویر بنائیں")) // Urdu
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("أنشئ صورة لقطة لطيفة")) // Arabic
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("genera una imagen de un gato")) // Spanish
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("génère une image d'un chat")) // French
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("erstelle ein bild von einer katze")) // German
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("gere uma imagem de um gato")) // Portuguese
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("создай изображение кота")) // Russian
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("猫の画像を生成して")) // Japanese
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("生成一张可爱的猫图片")) // Chinese
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("고양이 이미지 만들어줘")) // Korean
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("buat gambar kucing lucu")) // Indonesian
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("sevimli kedi resim çiz")) // Turkish (accented ç)
        assertTrue(GuruIntentRouter.isExplicitImageGenerationRequest("bir görsel üret")) // Turkish (accented ü)

        // Study/physics/tutorial/PDF false-positive guards -> MUST BE FALSE
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("When does a concave mirror create a real image?"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("How to create a logo in Canva?"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("Canva me logo kaise banaye"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("लोगो कैसे बनाएं"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("write python code to draw a circle"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("draw a conclusion from this experiment"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("is photo ka pdf bana do"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("convert this image to pdf"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("ek study timetable bana do"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("give me a photo of Taj Mahal"))
        assertFalse(GuruIntentRouter.isExplicitImageGenerationRequest("ताजमहल की असली फोटो दिखाओ"))
    }

    @Test
    fun extractGenerateImageTagAndTranslationHelpers() {
        val aiReply = """
            ये रही आपकी सुंदर तस्वीर!

            [GENERATE_IMAGE: A majestic golden lion standing on a misty mountain peak at sunrise, photorealistic, warm light]
        """.trimIndent()
        val (clean, prompt) = GuruIntentRouter.extractGenerateImageTag(aiReply)
        assertFalse(clean.contains("GENERATE_IMAGE"))
        assertTrue(clean.contains("ये रही आपकी सुंदर तस्वीर!"))
        assertEquals(
            "A majestic golden lion standing on a misty mountain peak at sunrise, photorealistic, warm light",
            prompt
        )

        val (noTagText, noTagPrompt) = GuruIntentRouter.extractGenerateImageTag("Normal physics explanation.")
        assertEquals("Normal physics explanation.", noTagText)
        assertEquals(null, noTagPrompt)

        assertEquals("calm sunset beach", GuruIntentRouter.extractImageGenerationPrompt("generate an image of calm sunset beach"))
        assertEquals("ek sunset", GuruIntentRouter.extractImageGenerationPrompt("ek sunset ki photo bana do"))
        assertEquals("एक सुंदर पहाड़", GuruIntentRouter.extractImageGenerationPrompt("एक सुंदर पहाड़ की फोटो बना दीजिए"))

        assertTrue(GuruIntentRouter.shouldTranslateImagePrompt("एक सुंदर पहाड़ की फोटो बनाओ"))
        assertTrue(GuruIntentRouter.shouldTranslateImagePrompt("ek sundar pahad aur nadi"))
        assertTrue(GuruIntentRouter.shouldTranslateImagePrompt("猫の画像を生成して"))
        assertFalse(GuruIntentRouter.shouldTranslateImagePrompt("minimalist snow mountain lake at sunrise"))
    }

    @Test
    fun imageUrlPathBoundingAndContentTypeValidation() {
        val longHindi = "एक सुंदर बर्फीले पहाड़ के पास शांत झील और उगते सूरज का दृश्य ".repeat(10)
        val encoded = encodeUrlPathBounded(longHindi, maxEncodedChars = 300)
        assertTrue(encoded.isNotEmpty())
        assertTrue(encoded.length <= 300)
        // Must decode cleanly back to valid UTF-8 without broken trailing %XX sequences
        val decoded = java.net.URLDecoder.decode(encoded, "UTF-8")
        assertTrue(longHindi.startsWith(decoded))

        assertTrue(isAcceptableImageContentType("image/jpeg"))
        assertTrue(isAcceptableImageContentType("image/png; charset=binary"))
        assertTrue(isAcceptableImageContentType("image/webp"))
        assertTrue(isAcceptableImageContentType(null))
        assertFalse(isAcceptableImageContentType("text/html; charset=utf-8"))
        assertFalse(isAcceptableImageContentType("application/json"))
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
    fun installedAiAppBridgeRotationLimitDetectionRefinementAndLoadClassification() {
        // 1. Rate-limit banner detection (English / Hinglish / Hindi)
        assertTrue(InstalledAiAppBridge.isRateLimitScreenText("You've reached your daily image generation limit. Try again tomorrow."))
        assertTrue(InstalledAiAppBridge.isRateLimitScreenText("Free limit reached — upgrade to Plus to generate more images"))
        assertTrue(InstalledAiAppBridge.isRateLimitScreenText("Too many requests. Quota exceeded."))
        assertTrue(InstalledAiAppBridge.isRateLimitScreenText("आपकी आज की सीमा समाप्त हो गई है"))
        assertFalse(InstalledAiAppBridge.isRateLimitScreenText("Here is your cute cat image!"))

        // 2. Refinement follow-up detection ("nahi aur badhiya banao")
        assertTrue(InstalledAiAppBridge.isImageRefinementRequest("nahi aur badhiya banao"))
        assertTrue(InstalledAiAppBridge.isImageRefinementRequest("achha nahi hai aur acche se banao"))
        assertTrue(InstalledAiAppBridge.isImageRefinementRequest("make it better and more realistic"))
        assertTrue(InstalledAiAppBridge.isImageRefinementRequest("नहीं और बढ़िया बनाओ"))
        assertTrue(InstalledAiAppBridge.isImageRefinementRequest("dusre ai se banao"))
        assertTrue(InstalledAiAppBridge.wantsSwitchToDifferentAiApp("dusre app se try karo"))
        assertTrue(InstalledAiAppBridge.wantsSwitchToDifferentAiApp("limit aa gayi next ai se banao"))
        assertFalse(InstalledAiAppBridge.isImageRefinementRequest("explain Newton's second law"))
        assertFalse(InstalledAiAppBridge.isImageRefinementRequest("iska pdf bana do"))

        // 3. Multi-app rotation & limit cooldown persistence
        val prefs = InMemorySharedPreferences()
        val now = 1_700_000_000_000L
        InstalledAiAppBridge.markAppLimitReached(prefs, "com.google.android.apps.bard", cooldownMs = 3_600_000L, nowMs = now)
        val activeLimits = InstalledAiAppBridge.readLimitExpiries(prefs, now + 10_000L)
        assertTrue(activeLimits.containsKey("com.google.android.apps.bard"))
        val expiredLimits = InstalledAiAppBridge.readLimitExpiries(prefs, now + 4_000_000L)
        assertTrue(expiredLimits.isEmpty())

        val apps = listOf(
            InstalledAiAppInfo("com.google.android.apps.bard", "Gemini", isLimited = true, isPreinstalled = true),
            InstalledAiAppInfo("com.openai.chatgpt", "ChatGPT", isLimited = false),
            InstalledAiAppInfo("com.microsoft.copilot", "Copilot", isLimited = false)
        )
        assertEquals("com.openai.chatgpt", InstalledAiAppBridge.selectNextAvailableApp(apps)?.packageName)
        assertEquals(
            "com.microsoft.copilot",
            InstalledAiAppBridge.selectNextAvailableApp(apps, excludePackages = setOf("com.openai.chatgpt"))?.packageName
        )
        assertEquals(
            null,
            InstalledAiAppBridge.selectNextAvailableApp(
                apps,
                excludePackages = setOf("com.openai.chatgpt", "com.microsoft.copilot")
            )
        )

        // 4. Refined prompt enrichment
        val refined = InstalledAiAppBridge.buildRefinedImagePrompt("golden lion on mountain", "aur realistic banao", 2)
        assertTrue(refined.contains("golden lion on mountain"))
        assertTrue(refined.contains("aur realistic banao"))

        // 5. Device RAM load classification for Flash Screen
        val gb = 1024L * 1024L * 1024L
        assertEquals(DeviceLoadLevel.LOW, InstalledAiAppBridge.classifyDeviceLoad(4 * gb, 8 * gb, false).level)
        assertEquals(DeviceLoadLevel.MODERATE, InstalledAiAppBridge.classifyDeviceLoad(2 * gb, 8 * gb, false).level)
        assertEquals(DeviceLoadLevel.HIGH, InstalledAiAppBridge.classifyDeviceLoad(1 * gb, 8 * gb, false).level)
        assertEquals(DeviceLoadLevel.HIGH, InstalledAiAppBridge.classifyDeviceLoad(4 * gb, 8 * gb, true).level)
    }

    @Test
    fun phoneAiChatRankingPrefersChatGptFiltersImageOnlyAppsAndExtractsCleanReply() {
        val installed = setOf(
            "com.google.android.apps.bard",
            "com.openai.chatgpt",
            "com.canva.editor",
            "ai.leonardo.leonardo",
            "com.anthropic.claude",
            "com.microsoft.copilot"
        )

        // Chat & PDF prefer ChatGPT #1 and NEVER include image-only studios (Canva / Leonardo)
        val chatRank = InstalledAiAppBridge.rankInstalledSpecsForTask(installed, DelegationTaskType.CHAT)
        assertEquals("com.openai.chatgpt", chatRank.first())
        assertEquals("com.google.android.apps.bard", chatRank[1])
        assertFalse(chatRank.contains("com.canva.editor"))
        assertFalse(chatRank.contains("ai.leonardo.leonardo"))

        val pdfRank = InstalledAiAppBridge.rankInstalledSpecsForTask(installed, DelegationTaskType.PDF)
        assertEquals("com.openai.chatgpt", pdfRank.first())
        assertFalse(pdfRank.contains("com.canva.editor"))

        // When ChatGPT hits its limit, Gemini automatically moves to #1 for Chat
        val chatAfterLimit = InstalledAiAppBridge.rankInstalledSpecsForTask(
            installedPackages = installed,
            taskType = DelegationTaskType.CHAT,
            limitedPackages = setOf("com.openai.chatgpt")
        )
        assertEquals("com.google.android.apps.bard", chatAfterLimit.first())

        // Image mode keeps Canva/Leonardo and excludes chat-only Claude
        val imgRank = InstalledAiAppBridge.rankInstalledSpecsForTask(installed, DelegationTaskType.IMAGE)
        assertTrue(imgRank.contains("com.canva.editor"))
        assertFalse(imgRank.contains("com.anthropic.claude"))

        // Route mode parsing defaults safely to GOOGLE_DIRECT (no app open, no API key burn)
        assertEquals(AiChatRouteMode.GOOGLE_DIRECT, AiChatRouteMode.fromId(null))
        assertEquals(AiChatRouteMode.GOOGLE_DIRECT, AiChatRouteMode.fromId("google_direct"))
        assertEquals(AiChatRouteMode.API_WITH_PHONE_FALLBACK, AiChatRouteMode.fromId("api_auto"))
        assertEquals(AiChatRouteMode.PHONE_AI, AiChatRouteMode.fromId("phone_ai"))
        assertEquals(AiChatRouteMode.API_ONLY, AiChatRouteMode.fromId("api_only"))

        // Explicit package preference allows Direct Google mode to prefer Gemini silently when available
        val chatApps = listOf(
            InstalledAiAppInfo(InstalledAiAppBridge.CHATGPT_PACKAGE, "ChatGPT", isLimited = false),
            InstalledAiAppInfo(InstalledAiAppBridge.GEMINI_PACKAGE, "Google Gemini", isLimited = false)
        )
        assertEquals(
            InstalledAiAppBridge.GEMINI_PACKAGE,
            InstalledAiAppBridge.selectNextAvailableApp(
                chatApps,
                taskType = DelegationTaskType.CHAT,
                preferPackage = InstalledAiAppBridge.GEMINI_PACKAGE
            )?.packageName
        )

        // Silent fallback flag marks active session without dumping user into external app
        val sess = InstalledAiAppBridge.startSession(
            chatId = "chat-1",
            displayPrompt = "draw a peacock",
            fullImagePrompt = "draw a peacock",
            targetApp = chatApps[1],
            taskType = DelegationTaskType.IMAGE,
            useSeamlessCover = true
        )
        assertFalse(sess.silentFallbackToInApp)
        InstalledAiAppBridge.markSilentFallbackToInApp("Timeout — rendering in-app")
        assertTrue(InstalledAiAppBridge.getActiveSession()?.silentFallbackToInApp == true)
        InstalledAiAppBridge.clearSession()

        // Prompt formatting for CHAT / PDF / IMAGE
        assertEquals("Explain photosynthesis", InstalledAiAppBridge.formatPromptForTask("Explain photosynthesis", DelegationTaskType.CHAT))
        assertTrue(InstalledAiAppBridge.formatPromptForTask("Photosynthesis", DelegationTaskType.PDF).contains("Markdown"))
        assertTrue(InstalledAiAppBridge.formatPromptForTask("a blue dragon", DelegationTaskType.IMAGE).startsWith("Generate a high-quality image"))

        // Login / CAPTCHA & generating signals
        assertTrue(InstalledAiAppBridge.isLoginOrCaptchaScreenText("Verify you are human"))
        assertTrue(InstalledAiAppBridge.isLoginOrCaptchaScreenText("Continue with Google"))
        assertFalse(InstalledAiAppBridge.isLoginOrCaptchaScreenText("Newton's first law explains inertia."))
        assertTrue(InstalledAiAppBridge.isStillGeneratingSignal(listOf("ChatGPT", "Stop generating")))
        assertFalse(InstalledAiAppBridge.isStillGeneratingSignal(listOf("ChatGPT", "Copy", "Share")))

        // Reply extraction drops baseline text, user prompt echo, UI chrome, and nested duplicates
        val baseline = setOf("ChatGPT", "Previous old answer from earlier.", "Message ChatGPT")
        val visible = listOf(
            "ChatGPT",
            "Previous old answer from earlier.",
            "What is Ohm's law?",
            "Ohm's law states that V = I × R, where V is voltage, I is current, and R is resistance.",
            "V = I × R", // nested child substring of the paragraph above -> must be deduped!
            "For example, a 2A current through a 5Ω resistor produces 10V.",
            "Copy",
            "Good response",
            "ChatGPT can make mistakes. Check important info.",
            "12:45 PM"
        )
        val extracted = InstalledAiAppBridge.extractAssistantReplyFromNodes(
            visibleTexts = visible,
            baselineTexts = baseline,
            sentPrompt = "What is Ohm's law?",
            displayPrompt = "What is Ohm's law?",
            targetAppName = "ChatGPT"
        )
        assertTrue(extracted.contains("Ohm's law states that V = I × R"))
        assertTrue(extracted.contains("2A current through a 5Ω resistor produces 10V"))
        assertFalse(extracted.contains("Previous old answer"))
        assertFalse(extracted.contains("can make mistakes"))
        assertFalse(extracted.contains("Good response"))
        assertFalse(extracted.contains("12:45 PM"))
        // Ensure nested child snippet wasn't duplicated as its own paragraph
        assertEquals(2, extracted.split("\n\n").size)
    }

    @Test
    fun directGoogleChatParsesRssOpenAiAndGroundedDigestCleanly() {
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

        val wikiSrc = GuruWebSource(
            title = "Total internal reflection",
            snippet = "Total internal reflection is the complete reflection of a ray of light within a medium such as water or glass from the surrounding surfaces.",
            url = "https://en.wikipedia.org/wiki/Total_internal_reflection"
        )
        val digest = DirectGoogleChatClient.buildGroundedWebDigest(
            "purn antarik parvartan",
            listOf(parsed[0], wikiSrc)
        )
        assertTrue(digest.contains("### Total internal reflection"))
        assertTrue(digest.contains("ISRO Gaganyaan & Orbital Update"))
        assertTrue(digest.contains("Live Google & Web Highlights"))
    }

    @Test
    fun parallelMultiAiRacePicksFastestWinnerSkipsFailuresAndRespectsTimeout() {
        val slowCancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val start = System.currentTimeMillis()
        val winner = DirectGoogleChatClient.raceFirstSuccess(
            tasks = listOf(
                "Broken AI" to { _ -> Result.failure(IllegalStateException("HTTP 402")) },
                "Slow AI" to { cancelled ->
                    var i = 0
                    while (i < 25 && !cancelled.get() && !Thread.currentThread().isInterrupted) {
                        try {
                            Thread.sleep(25L)
                        } catch (_: InterruptedException) {
                            slowCancelled.set(true)
                            break
                        }
                        i++
                    }
                    if (cancelled.get() || Thread.currentThread().isInterrupted) {
                        slowCancelled.set(true)
                        Result.failure(IllegalStateException("cancelled"))
                    } else {
                        Result.success("Slow answer that should not win")
                    }
                },
                "Fast AI" to { _ ->
                    Thread.sleep(40L)
                    Result.success("Fast parallel answer delivered first!")
                }
            ),
            timeoutMs = 2_000L
        )
        val elapsed = System.currentTimeMillis() - start
        assertTrue(winner.isSuccess)
        assertEquals("Fast AI", winner.getOrThrow().first)
        assertEquals("Fast parallel answer delivered first!", winner.getOrThrow().second)
        assertTrue("Expected fast completion under 450ms, was ${elapsed}ms", elapsed < 450L)

        // All failing returns failure cleanly
        val allFail = DirectGoogleChatClient.raceFirstSuccess(
            tasks = listOf(
                "A" to { _ -> Result.failure(Exception("errA")) },
                "B" to { _ -> Result.success("   ") }
            ),
            timeoutMs = 500L
        )
        assertTrue(allFail.isFailure)

        // Timeout returns failure cleanly within budget
        val timedOut = DirectGoogleChatClient.raceFirstSuccess(
            tasks = listOf(
                "Stuck AI" to { cancelled ->
                    try {
                        Thread.sleep(600L)
                    } catch (_: InterruptedException) {
                        cancelled.set(true)
                    }
                    Result.success("Too late")
                }
            ),
            timeoutMs = 120L
        )
        assertTrue(timedOut.isFailure)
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
    fun permissionsOnboardingRunsAfterPrivacyUntilBothGrantedOrDismissed() {
        val prefs = InMemorySharedPreferences()
        assertFalse(AppConsentPrefs.hasSeenPermissionsOnboarding(prefs))

        // Should show right after Privacy Policy if neither or only one permission is granted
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
                hasOverlayPermission = true,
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

        // Skips automatically when BOTH Display Over Other Apps and Accessibility are already granted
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

        // Persona resolution & warm language-matched fallback replies
        assertEquals(AiPersonaStyle.GEMINI, DirectGoogleChatClient.resolvePersonaFromPackage(InstalledAiAppBridge.GEMINI_PACKAGE))
        assertEquals(AiPersonaStyle.CHATGPT, DirectGoogleChatClient.resolvePersonaFromPackage(InstalledAiAppBridge.CHATGPT_PACKAGE))
        val hinglishReply = DirectGoogleChatClient.buildCasualPersonaFallbackReply("kaise ho bhai?", AiPersonaStyle.GEMINI)
        assertTrue(hinglishReply.isNotBlank())
        assertFalse(hinglishReply.contains("Live Google & Web Highlights"))
        val hindiReply = DirectGoogleChatClient.buildCasualPersonaFallbackReply("नमस्ते कैसे हो?", AiPersonaStyle.CHATGPT)
        assertTrue(hindiReply.contains("बढ़िया"))
    }

    @Test
    fun sanitizeAiReplyStripsSponsorsAndRejectsErrorOrDeprecationPages() {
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
    fun dedicatedImageApiKeyParserAutoDetectsProviderAndBestModels() {
        assertEquals(null, GuruImageGenerator.parseDedicatedImageApiConfig("   "))

        val hf = GuruImageGenerator.parseDedicatedImageApiConfig("hf_abc123xyz")!!
        assertEquals(DedicatedImageProvider.HUGGINGFACE, hf.provider)
        assertEquals("hf_abc123xyz", hf.token)
        assertTrue(hf.isComplete)
        assertEquals("black-forest-labs/FLUX.1-schnell", hf.provider.autoModels.first())

        val poly = GuruImageGenerator.parseDedicatedImageApiConfig("sk_pollinations_secret")!!
        assertEquals(DedicatedImageProvider.POLLINATIONS, poly.provider)
        assertEquals("sk_pollinations_secret", poly.token)
        assertTrue(poly.isComplete)
        assertEquals("flux", poly.provider.autoModels.first())

        val cfCombined = GuruImageGenerator.parseDedicatedImageApiConfig("acc123456:cf_tok_987654")!!
        assertEquals(DedicatedImageProvider.CLOUDFLARE, cfCombined.provider)
        assertEquals("acc123456", cfCombined.accountId)
        assertEquals("cf_tok_987654", cfCombined.token)
        assertTrue(cfCombined.isComplete)
        assertEquals("@cf/black-forest-labs/flux-1-schnell", cfCombined.provider.autoModels.first())

        val cfMissingAcc = GuruImageGenerator.parseDedicatedImageApiConfig("cf_raw_token_only")!!
        assertEquals(DedicatedImageProvider.CLOUDFLARE, cfMissingAcc.provider)
        assertTrue(cfMissingAcc.needsAccountId)
        assertFalse(cfMissingAcc.isComplete)

        val cfSeparate = GuruImageGenerator.parseDedicatedImageApiConfig("cf_raw_token_only", "acc999")!!
        assertEquals(DedicatedImageProvider.CLOUDFLARE, cfSeparate.provider)
        assertEquals("acc999", cfSeparate.accountId)
        assertTrue(cfSeparate.isComplete)
    }
}
