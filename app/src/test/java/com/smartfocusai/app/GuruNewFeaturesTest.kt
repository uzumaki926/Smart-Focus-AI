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
}
