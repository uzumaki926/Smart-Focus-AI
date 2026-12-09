package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Curated core NCERT / school-syllabus diagrams rendered natively on Android [Canvas] at **≤720p**
 * (`720×500` or `720×520` crisp PNG) using real system sans-serif fonts and exact dot-anchored
 * straight pointer lines — guaranteeing **0% spelling mistakes** and **100% accurate label placement**.
 */
internal enum class NcertDiagramKey(
    val title: String,
    val subject: String,
    val partsSummary: List<StudyDiagramPart>
) {
    STOMATA(
        title = "Structure of Stomata (Open & Closed)",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Guard Cells", "Bean-shaped cells controlling pore opening and closing"),
            StudyDiagramPart("Stomatal Pore", "Central aperture for CO₂ / O₂ gas exchange & transpiration"),
            StudyDiagramPart("Chloroplasts", "Green plastids inside guard cells performing photosynthesis"),
            StudyDiagramPart("Nucleus", "Control center inside each guard cell"),
            StudyDiagramPart("Vacuole", "Holds water; drives turgor pressure change"),
            StudyDiagramPart("Epidermal Cells", "Surrounding leaf surface cells lacking chloroplasts"),
            StudyDiagramPart("Thick Inner Wall", "Inelastic inner wall making guard cells curve outward")
        )
    ),
    PLANT_CELL(
        title = "Structure of a Typical Plant Cell",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Cell Wall", "Rigid cellulose outer layer providing shape & protection"),
            StudyDiagramPart("Cell Membrane", "Selectively permeable inner plasma membrane"),
            StudyDiagramPart("Large Vacuole", "Stores cell sap and maintains turgidity"),
            StudyDiagramPart("Nucleus", "Contains DNA and directs cell activities"),
            StudyDiagramPart("Nucleolus", "Dense region inside nucleus making ribosomes"),
            StudyDiagramPart("Chloroplast", "Site of photosynthesis containing chlorophyll"),
            StudyDiagramPart("Mitochondrion", "Powerhouse of the cell releasing ATP energy"),
            StudyDiagramPart("Golgi Apparatus", "Packages and transports proteins & lipids"),
            StudyDiagramPart("Endoplasmic Reticulum", "Network for protein & lipid synthesis"),
            StudyDiagramPart("Cytoplasm", "Jelly-like fluid holding all organelles")
        )
    ),
    ANIMAL_CELL(
        title = "Structure of a Typical Animal Cell",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Plasma Membrane", "Flexible outer selectively permeable boundary"),
            StudyDiagramPart("Nucleus", "Genetic control center containing chromosomes"),
            StudyDiagramPart("Nucleolus", "Synthesizes ribosomal RNA inside nucleus"),
            StudyDiagramPart("Mitochondrion", "Generates ATP energy via cellular respiration"),
            StudyDiagramPart("Rough ER", "Membrane network studded with ribosomes"),
            StudyDiagramPart("Golgi Body", "Modifies, sorts, and packages secretions"),
            StudyDiagramPart("Lysosome", "Digestive vesicle removing cell waste"),
            StudyDiagramPart("Centrosome", "Organizes spindle fibers during cell division"),
            StudyDiagramPart("Ribosomes", "Tiny granules synthesizing proteins"),
            StudyDiagramPart("Cytoplasm", "Fluid matrix inside the cell membrane")
        )
    ),
    HUMAN_HEART(
        title = "Human Heart — Double Circulation",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Right Atrium", "Receives deoxygenated blood from body via vena cava"),
            StudyDiagramPart("Right Ventricle", "Pumps deoxygenated blood to lungs via pulmonary artery"),
            StudyDiagramPart("Left Atrium", "Receives oxygenated blood from lungs via pulmonary vein"),
            StudyDiagramPart("Left Ventricle", "Thick-walled chamber pumping oxygenated blood to body"),
            StudyDiagramPart("Aorta", "Largest artery carrying oxygenated blood to the body"),
            StudyDiagramPart("Pulmonary Artery", "Carries deoxygenated blood to the lungs"),
            StudyDiagramPart("Pulmonary Vein", "Brings oxygenated blood back from the lungs"),
            StudyDiagramPart("Vena Cava", "Returns deoxygenated blood from body to right atrium"),
            StudyDiagramPart("Septum", "Muscular wall separating oxygenated & deoxygenated sides")
        )
    ),
    NEURON(
        title = "Structure of a Neuron (Nerve Cell)",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Dendrites", "Branched fibers receiving incoming nerve signals"),
            StudyDiagramPart("Cell Body (Cyton)", "Main metabolic region containing cytoplasm & Nissl granules"),
            StudyDiagramPart("Nucleus", "Central control organelle inside the cell body"),
            StudyDiagramPart("Axon", "Long slender fiber conducting impulse away from cyton"),
            StudyDiagramPart("Myelin Sheath", "Insulating fatty layer speeding up conduction"),
            StudyDiagramPart("Node of Ranvier", "Gap between adjacent myelin segments"),
            StudyDiagramPart("Schwann Cell", "Cell that forms the myelin sheath around the axon"),
            StudyDiagramPart("Axon Terminals", "Branched endings transmitting impulse to next synapse")
        )
    ),
    NEPHRON(
        title = "Structure of a Nephron (Excretory Unit)",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Bowman's Capsule", "Cup-shaped sac enclosing the glomerulus"),
            StudyDiagramPart("Glomerulus", "Capillary tuft where ultrafiltration takes place"),
            StudyDiagramPart("Afferent Arteriole", "Brings unfiltered blood into glomerulus"),
            StudyDiagramPart("Efferent Arteriole", "Carries filtered blood out of glomerulus"),
            StudyDiagramPart("PCT", "Proximal Convoluted Tubule reabsorbing glucose & water"),
            StudyDiagramPart("Loop of Henle", "U-shaped tubule concentrating urine"),
            StudyDiagramPart("DCT", "Distal Convoluted Tubule balancing ions & pH"),
            StudyDiagramPart("Collecting Duct", "Gathers urine from nephrons to renal pelvis")
        )
    ),
    ATOM_STRUCTURE(
        title = "Bohr Atomic Model",
        subject = "Chemistry",
        partsSummary = listOf(
            StudyDiagramPart("Nucleus", "Dense positively charged center holding protons & neutrons"),
            StudyDiagramPart("Protons (p⁺)", "Positively charged particles in the nucleus"),
            StudyDiagramPart("Neutrons (n⁰)", "Neutral particles inside the nucleus"),
            StudyDiagramPart("Electrons (e⁻)", "Negatively charged particles revolving in fixed shells"),
            StudyDiagramPart("K, L, M Shells", "Discrete energy levels (max 2n² electrons per shell)")
        )
    ),
    PHOTOSYNTHESIS(
        title = "Process of Photosynthesis",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Sunlight", "Light energy absorbed by chlorophyll in leaves"),
            StudyDiagramPart("Carbon Dioxide (CO₂)", "Absorbed from air through stomatal pores"),
            StudyDiagramPart("Water & Minerals", "Absorbed by roots and carried up via xylem"),
            StudyDiagramPart("Chlorophyll", "Green pigment in leaf chloroplasts trapping light"),
            StudyDiagramPart("Glucose (C₆H₁₂O₆)", "Food synthesized and stored as starch"),
            StudyDiagramPart("Oxygen (O₂)", "Life-supporting gas released into the air")
        )
    ),
    WATER_CYCLE(
        title = "The Water Cycle (Hydrological Cycle)",
        subject = "Geography",
        partsSummary = listOf(
            StudyDiagramPart("Solar Radiation", "Sun's heat warms surface water bodies"),
            StudyDiagramPart("Evaporation", "Liquid water converts into water vapor & rises"),
            StudyDiagramPart("Transpiration", "Water vapor released from plant leaves"),
            StudyDiagramPart("Condensation", "Water vapor cools high up to form clouds"),
            StudyDiagramPart("Precipitation", "Water falls back as rain, snow, or hail"),
            StudyDiagramPart("Surface Runoff", "Rainwater flows down slopes into rivers & oceans"),
            StudyDiagramPart("Groundwater", "Water seeping underground (infiltration / percolation)")
        )
    ),
    FLOWER_PARTS(
        title = "Longitudinal Section of a Flower",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Petal (Corolla)", "Brightly colored part attracting pollinators"),
            StudyDiagramPart("Sepal (Calyx)", "Green outer leaf protecting the flower bud"),
            StudyDiagramPart("Anther", "Male tip of stamen producing pollen grains"),
            StudyDiagramPart("Filament", "Slender stalk supporting the anther"),
            StudyDiagramPart("Stigma", "Sticky top of pistil receiving pollen"),
            StudyDiagramPart("Style", "Tube connecting stigma down to ovary"),
            StudyDiagramPart("Ovary", "Swollen base forming fruit after fertilization"),
            StudyDiagramPart("Ovules", "Inside ovary; develop into seeds"),
            StudyDiagramPart("Receptacle", "Swollen stem base holding floral parts")
        )
    ),
    ELECTRIC_CIRCUIT(
        title = "Simple Electric Circuit (Ohm's Law)",
        subject = "Physics",
        partsSummary = listOf(
            StudyDiagramPart("Battery (V)", "Provides potential difference driving electric current"),
            StudyDiagramPart("Switch / Key (K)", "Opens or closes the circuit path"),
            StudyDiagramPart("Ammeter (A)", "Connected in series to measure current (amperes)"),
            StudyDiagramPart("Resistor (R)", "Opposes current flow; follows V = I × R"),
            StudyDiagramPart("Voltmeter (V)", "Connected in parallel across R to measure voltage"),
            StudyDiagramPart("Current (I)", "Conventional direction flows from (+) to (−) terminal")
        )
    ),
    RESPIRATORY_SYSTEM(
        title = "Human Respiratory System",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Nasal Cavity", "Warms, moistens, and filters inhaled air"),
            StudyDiagramPart("Pharynx", "Common passage for air and food"),
            StudyDiagramPart("Larynx", "Voice box housing vocal cords"),
            StudyDiagramPart("Trachea", "Windpipe supported by C-shaped cartilage rings"),
            StudyDiagramPart("Bronchi", "Two main branches entering left & right lungs"),
            StudyDiagramPart("Bronchioles", "Finer branching airways inside the lungs"),
            StudyDiagramPart("Alveoli", "Balloon-like sacs for O₂ / CO₂ gas exchange"),
            StudyDiagramPart("Diaphragm", "Dome-shaped muscle powering breathing")
        )
    ),
    DIGESTIVE_SYSTEM(
        title = "Human Digestive System",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Mouth (Buccal Cavity)", "Chews food; salivary amylase starts starch digestion"),
            StudyDiagramPart("Oesophagus", "Food pipe moving bolus via peristalsis"),
            StudyDiagramPart("Liver", "Secretes bile juice to emulsify fats"),
            StudyDiagramPart("Gall Bladder", "Stores and concentrates bile juice"),
            StudyDiagramPart("Stomach", "Secretes HCl, pepsin & mucus for protein digestion"),
            StudyDiagramPart("Pancreas", "Secretes trypsin, lipase & pancreatic amylase"),
            StudyDiagramPart("Small Intestine", "Main site of complete digestion & villi absorption"),
            StudyDiagramPart("Large Intestine", "Absorbs remaining water and forms faeces"),
            StudyDiagramPart("Rectum & Anus", "Stores and expels undigested waste")
        )
    ),
    DNA_DOUBLE_HELIX(
        title = "DNA Double Helix Structure",
        subject = "Biology",
        partsSummary = listOf(
            StudyDiagramPart("Sugar-Phosphate Backbone", "Alternating deoxyribose sugar & phosphate strands"),
            StudyDiagramPart("Adenine – Thymine (A–T)", "Complementary pair joined by 2 hydrogen bonds"),
            StudyDiagramPart("Guanine – Cytosine (G–C)", "Complementary pair joined by 3 hydrogen bonds"),
            StudyDiagramPart("Hydrogen Bonds", "Weak bonds holding complementary bases together"),
            StudyDiagramPart("Major Groove", "Wide helical indent where proteins bind DNA"),
            StudyDiagramPart("Minor Groove", "Narrower indent along the double helix")
        )
    ),
    EARTH_LAYERS(
        title = "Internal Layers of the Earth",
        subject = "Geography",
        partsSummary = listOf(
            StudyDiagramPart("Crust", "Outermost thin solid rock shell (5–70 km thick)"),
            StudyDiagramPart("Mantle", "Thick semi-solid silicate rock layer (~2,900 km)"),
            StudyDiagramPart("Outer Core", "Liquid iron-nickel layer generating magnetic field"),
            StudyDiagramPart("Inner Core", "Super-hot solid iron-nickel sphere at the center")
        )
    ),
    SOLAR_SYSTEM(
        title = "The Solar System (Order of Planets)",
        subject = "Geography",
        partsSummary = listOf(
            StudyDiagramPart("Sun", "Central star holding planets in orbit by gravity"),
            StudyDiagramPart("Inner Rocky Planets", "Mercury, Venus, Earth, Mars"),
            StudyDiagramPart("Asteroid Belt", "Rocky bodies orbiting between Mars and Jupiter"),
            StudyDiagramPart("Outer Giant Planets", "Jupiter, Saturn, Uranus, Neptune")
        )
    )
}

internal data class BohrElementSpec(
    val name: String,
    val symbol: String,
    val atomicNumber: Int,
    val neutrons: Int,
    val shells: List<Int>
)

/**
 * Pure-JVM matcher mapping EN / Hinglish / Hindi student prompts to our zero-typo vector NCERT
 * diagram catalog. Returns `null` for specialized or unique topics (which use the AI image model
 * in **text-free** mode + real Android font label overlay!).
 */
internal object GuruNcertVectorCatalog {

    private val BOHR_ELEMENTS = listOf(
        BohrElementSpec("Hydrogen", "H", 1, 0, listOf(1)),
        BohrElementSpec("Helium", "He", 2, 2, listOf(2)),
        BohrElementSpec("Lithium", "Li", 3, 4, listOf(2, 1)),
        BohrElementSpec("Beryllium", "Be", 4, 5, listOf(2, 2)),
        BohrElementSpec("Boron", "B", 5, 6, listOf(2, 3)),
        BohrElementSpec("Carbon", "C", 6, 6, listOf(2, 4)),
        BohrElementSpec("Nitrogen", "N", 7, 7, listOf(2, 5)),
        BohrElementSpec("Oxygen", "O", 8, 8, listOf(2, 6)),
        BohrElementSpec("Fluorine", "F", 9, 10, listOf(2, 7)),
        BohrElementSpec("Neon", "Ne", 10, 10, listOf(2, 8)),
        BohrElementSpec("Sodium", "Na", 11, 12, listOf(2, 8, 1)),
        BohrElementSpec("Magnesium", "Mg", 12, 12, listOf(2, 8, 2)),
        BohrElementSpec("Aluminium", "Al", 13, 14, listOf(2, 8, 3)),
        BohrElementSpec("Silicon", "Si", 14, 14, listOf(2, 8, 4)),
        BohrElementSpec("Phosphorus", "P", 15, 16, listOf(2, 8, 5)),
        BohrElementSpec("Sulfur", "S", 16, 16, listOf(2, 8, 6)),
        BohrElementSpec("Chlorine", "Cl", 17, 18, listOf(2, 8, 7)),
        BohrElementSpec("Argon", "Ar", 18, 22, listOf(2, 8, 8)),
        BohrElementSpec("Potassium", "K", 19, 20, listOf(2, 8, 8, 1)),
        BohrElementSpec("Calcium", "Ca", 20, 20, listOf(2, 8, 8, 2))
    )

    fun parseBohrElement(rawPrompt: String): BohrElementSpec {
        val lower = rawPrompt.lowercase(Locale.US)
        if (lower.contains("aluminum")) return BOHR_ELEMENTS.first { it.symbol == "Al" }
        if (lower.contains("sulphur")) return BOHR_ELEMENTS.first { it.symbol == "S" }
        BOHR_ELEMENTS.firstOrNull { Regex("""\b${it.name.lowercase(Locale.US)}\b""").containsMatchIn(lower) }
            ?.let { return it }
        return BOHR_ELEMENTS.first { it.symbol == "C" } // Carbon-12 classic NCERT textbook default
    }

    fun matchTopicKey(rawPrompt: String): NcertDiagramKey? {
        val p = rawPrompt.trim().lowercase(Locale.US)
        if (p.isBlank()) return null

        // Do not hijack explicit math equations, optics ray diagrams, timelines, or flowcharts
        if (Regex("""\b(time\s*line|flow\s*chart|algorithm|ray\s+diagram|concave|convex|prism|glass\s+slab)\b""").containsMatchIn(p)) {
            return null
        }

        return when {
            Regex("""\b(stomat(a|al)|guard\s+cells?|रंध्र|स्टोमेटा)\b|स्टोमेटा|रंध्र""").containsMatchIn(p) ->
                NcertDiagramKey.STOMATA
            Regex("""\b(plant\s+cell|padap\s+koshika)\b|पादप\s*कोशिका""").containsMatchIn(p) ->
                NcertDiagramKey.PLANT_CELL
            Regex("""\b(animal\s+cell|jantu\s+koshika)\b|जंतु\s*कोशिका""").containsMatchIn(p) ->
                NcertDiagramKey.ANIMAL_CELL
            Regex("""\b(human\s+heart|heart\s+diagram|heart\s+structure|heart\s+ka|double\s+circulation|hriday)\b|मानव\s*हृदय|हृदय\s*का""").containsMatchIn(p) ->
                NcertDiagramKey.HUMAN_HEART
            Regex("""\b(neuron|nerve\s+cell|tantrika\s+koshika)\b|न्यूरॉन|तंत्रिका\s*कोशिका""").containsMatchIn(p) ->
                NcertDiagramKey.NEURON
            Regex("""\b(nephron|bowman.?s\s+capsule|loop\s+of\s+henle|vrikkanu)\b|नेफ्रॉन|वृक्काणु""").containsMatchIn(p) ->
                NcertDiagramKey.NEPHRON
            Regex("""\b(structure\s+of\s+(an?\s+)?atom|atomic\s+structure|bohr.?s?\s+(atomic\s+)?model|atom\s+ka\s+diagram|parmanu\s+sanrachna|bohr\s+diagram)\b|परमाणु\s*(संरचना|मॉडल)""").containsMatchIn(p) ->
                NcertDiagramKey.ATOM_STRUCTURE
            Regex("""\b(photosynthesis|prakash\s+sanshleshan)\b|प्रकाश\s*संश्लेषण""").containsMatchIn(p) ->
                NcertDiagramKey.PHOTOSYNTHESIS
            Regex("""\b(water\s+cycle|hydrological\s+cycle|jal\s+chakra)\b|जल\s*चक्र""").containsMatchIn(p) ->
                NcertDiagramKey.WATER_CYCLE
            Regex("""\b(parts\s+of\s+(a\s+)?flower|(?:longitudinal|cross)[- ]section\s+of\s+(a\s+)?flower|l\.?s\.?\s+of\s+(a\s+)?flower|flower\s+(cross[- ]section|diagram|structure|l\.?s\.?|ka\s+diagram|parts)|bisexual\s+flower|pushp\s+ki\s+sanrachna|phool\s+ka)\b|पुष्प\s*की\s*संरचना|फूल\s*के\s*भाग""").containsMatchIn(p) ->
                NcertDiagramKey.FLOWER_PARTS
            Regex("""\b((simple\s+)?electric\s+circuit|ohm.?s\s+law\s+circuit|dc\s+circuit|vidyut\s+paripath|circuit\s+diagram)\b|विद्युत\s*परिपथ""").containsMatchIn(p) &&
                !Regex("""\b(parallel\s+and\s+series|logic\s+gate|transistor|rectifier|wheatstone|kirchhoff|arduino|op[- ]?amp|pcb)\b""").containsMatchIn(p) ->
                NcertDiagramKey.ELECTRIC_CIRCUIT
            Regex("""\b(respiratory\s+system|human\s+lungs|breathing\s+system|shwasan\s+tantra)\b|श्वसन\s*तंत्र""").containsMatchIn(p) ->
                NcertDiagramKey.RESPIRATORY_SYSTEM
            Regex("""\b(digestive\s+system|alimentary\s+canal|pachan\s+tantra)\b|पाचन\s*तंत्र""").containsMatchIn(p) ->
                NcertDiagramKey.DIGESTIVE_SYSTEM
            Regex("""\b(dna\s+(double\s+helix|structure|diagram|molecule|ka)|double\s+helix)\b|डीएनए""").containsMatchIn(p) ->
                NcertDiagramKey.DNA_DOUBLE_HELIX
            Regex("""\b(layers\s+of\s+(the\s+)?earth|internal\s+structure\s+of\s+(the\s+)?earth|earth.?s?\s+interior|crust\s+mantle\s+core|prithvi\s+ki\s+part)\b|पृथ्वी\s*की\s*(परत|आंतरिक)""").containsMatchIn(p) ->
                NcertDiagramKey.EARTH_LAYERS
            Regex("""\b(solar\s+system|saur\s+mandal|planets\s+orbit)\b|सौर\s*मंडल|सोलर\s*सिस्टम""").containsMatchIn(p) ->
                NcertDiagramKey.SOLAR_SYSTEM
            else -> null
        }
    }
}

internal object GuruNcertVectorDiagrams {

    private const val W = 720
    private const val H = 520

    private val BG_PAPER = Color.WHITE
    private val INK = Color.parseColor("#111827")
    private val SLATE = Color.parseColor("#334155")
    private val MUTED = Color.parseColor("#64748B")
    private val BORDER = Color.parseColor("#CBD5E1")
    private val HEADER_BG = Color.parseColor("#F1F5F9")
    private val FOOTER_BG = Color.parseColor("#F8FAFC")

    private fun fill(hex: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor(hex)
    }

    private fun stroke(hex: String, width: Float = 2f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor(hex)
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun textPaint(size: Float, bold: Boolean = false, color: Int = INK, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            this.color = color
            textAlign = align
        }

    fun render(context: Context, key: NcertDiagramKey, rawPrompt: String, pencilStyle: Boolean = false): RenderedBitmapFile {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(bmp)
            c.drawColor(BG_PAPER)

            val customTitle = if (key == NcertDiagramKey.ATOM_STRUCTURE) {
                val el = GuruNcertVectorCatalog.parseBohrElement(rawPrompt)
                "Bohr Atomic Model — ${el.name} (${el.symbol}, Z = ${el.atomicNumber})"
            } else {
                key.title
            }

            drawHeaderAndFrame(c, customTitle, key.subject)

            val footerNote: String = when (key) {
                NcertDiagramKey.STOMATA -> {
                    drawStomata(c)
                    "Open Stoma: turgid guard cells bend outward  •  Closed Stoma: flaccid guard cells collapse inward"
                }
                NcertDiagramKey.PLANT_CELL -> {
                    drawPlantCell(c)
                    "Eukaryotic Plant Cell — fixed polygonal shape due to rigid cellulose cell wall & large central vacuole"
                }
                NcertDiagramKey.ANIMAL_CELL -> {
                    drawAnimalCell(c)
                    "Eukaryotic Animal Cell — lacks cell wall, chloroplasts & large central vacuole"
                }
                NcertDiagramKey.HUMAN_HEART -> {
                    drawHumanHeart(c)
                    "Blue arrows: Deoxygenated blood (Body → RA → RV → Lungs)  •  Red arrows: Oxygenated blood (Lungs → LA → LV → Body)"
                }
                NcertDiagramKey.NEURON -> {
                    drawNeuron(c)
                    "Impulse direction: Dendrites → Cell Body (Cyton) → Axon → Axon Terminals → Synapse"
                }
                NcertDiagramKey.NEPHRON -> {
                    drawNephron(c)
                    "Urine formation: Ultrafiltration (Glomerulus) → Selective Reabsorption (Tubule) → Secretion → Collecting Duct"
                }
                NcertDiagramKey.ATOM_STRUCTURE -> {
                    val el = GuruNcertVectorCatalog.parseBohrElement(rawPrompt)
                    drawBohrAtom(c, el)
                    val cfg = el.shells.mapIndexed { i, n -> "${"KLMN"[i]}=$n" }.joinToString(", ")
                    "${el.name} (${el.symbol}):  Protons = ${el.atomicNumber}  •  Neutrons = ${el.neutrons}  •  Electrons = ${el.atomicNumber}  •  Config: $cfg"
                }
                NcertDiagramKey.PHOTOSYNTHESIS -> {
                    drawPhotosynthesis(c)
                    "Equation:  6CO₂ + 6H₂O  —(Sunlight / Chlorophyll)→  C₆H₁₂O₆ (Glucose) + 6O₂"
                }
                NcertDiagramKey.WATER_CYCLE -> {
                    drawWaterCycle(c)
                    "Continuous movement of water: Evaporation / Transpiration → Condensation → Precipitation → Collection"
                }
                NcertDiagramKey.FLOWER_PARTS -> {
                    drawFlowerParts(c)
                    "Male whorl (Stamen): Anther + Filament  •  Female whorl (Pistil): Stigma + Style + Ovary"
                }
                NcertDiagramKey.ELECTRIC_CIRCUIT -> {
                    drawElectricCircuit(c)
                    "Ohm's Law:  V = I × R   •   Ammeter (A) always in series   •   Voltmeter (V) always in parallel"
                }
                NcertDiagramKey.RESPIRATORY_SYSTEM -> {
                    drawRespiratorySystem(c)
                    "Path of air: Nose → Pharynx → Larynx → Trachea → Bronchi → Bronchioles → Alveoli (gas exchange)"
                }
                NcertDiagramKey.DIGESTIVE_SYSTEM -> {
                    drawDigestiveSystem(c)
                    "Alimentary canal: Mouth → Oesophagus → Stomach → Small Intestine → Large Intestine → Rectum & Anus"
                }
                NcertDiagramKey.DNA_DOUBLE_HELIX -> {
                    drawDnaHelix(c)
                    "Chargaff's Rule: Adenine (A) = Thymine (T) [2 H-bonds]  •  Guanine (G) = Cytosine (C) [3 H-bonds]"
                }
                NcertDiagramKey.EARTH_LAYERS -> {
                    drawEarthLayers(c)
                    "Earth's mean radius ≈ 6,371 km  •  Temperature and density increase from Crust toward Inner Core"
                }
                NcertDiagramKey.SOLAR_SYSTEM -> {
                    drawSolarSystem(c)
                    "Order from Sun: Mercury, Venus, Earth, Mars  [Asteroid Belt]  Jupiter, Saturn, Uranus, Neptune"
                }
            }

            drawFooter(c, footerNote)
            drawBorder(c)

            if (pencilStyle) applyPencilGraphiteStyle(bmp)
            val file = savePng(context, bmp)
            return RenderedBitmapFile(
                path = file.absolutePath,
                width = W,
                height = H,
                summaryMarkdown = if (pencilStyle) {
                    "**${key.subject} · Pencil-Sketch Diagram** *(hand-drawn graphite look, generated on device)*"
                } else {
                    "**${key.subject} · Exact Labeled NCERT Diagram** *(zero AI text distortion)*"
                }
            )
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Converts the colorful diagram into a pencil/graphite look: luminance-based grayscale
     * with a slight contrast boost and a faint warm (graphite) tint, keeping paper white and
     * text/labels crisp so the result reads like a hand-drawn pencil sketch.
     */
    private fun applyPencilGraphiteStyle(bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            if (a == 0) continue
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            var lum = 0.299f * r + 0.587f * g + 0.114f * b
            lum = ((lum - 128f) * 1.22f + 133f).coerceIn(0f, 255f)
            val gray = lum.toInt()
            val rr = (gray * 0.97f).toInt().coerceIn(0, 255)
            val gg = (gray * 0.96f).toInt().coerceIn(0, 255)
            val bb = (gray * 0.98f).toInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun savePng(context: Context, bmp: Bitmap): File {
        val dir = File(context.filesDir, "guru_ai_images").apply { if (!exists()) mkdirs() }
        val file = File(dir, "ncert_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.png")
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        file.writeBytes(bos.toByteArray())
        return file
    }

    private fun drawHeaderAndFrame(c: Canvas, title: String, subject: String) {
        c.drawRect(0f, 0f, W.toFloat(), 54f, Paint().apply { color = HEADER_BG })
        c.drawLine(0f, 54f, W.toFloat(), 54f, Paint().apply { color = BORDER; strokeWidth = 1.4f })

        val accent = when (subject) {
            "Biology" -> Color.parseColor("#059669")
            "Physics" -> Color.parseColor("#2563EB")
            "Chemistry" -> Color.parseColor("#7C3AED")
            "Geography" -> Color.parseColor("#0284C7")
            else -> Color.parseColor("#0F766E")
        }
        c.drawRect(0f, 0f, 7f, 54f, Paint().apply { color = accent })

        val tp = textPaint(16.5f, bold = true, color = INK)
        var shown = title
        while (shown.length > 10 && tp.measureText(shown) > W - 190f) {
            shown = shown.dropLast(1)
        }
        if (shown != title) shown = shown.trimEnd() + "…"
        c.drawText(shown, 20f, 33f, tp)

        val badge = "$subject · NCERT"
        val bp = textPaint(10.5f, bold = true, color = accent, align = Paint.Align.CENTER)
        val bw = bp.measureText(badge) + 18f
        val rect = RectF(W - bw - 14f, 15f, W - 14f, 39f)
        c.drawRoundRect(rect, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(26, Color.red(accent), Color.green(accent), Color.blue(accent))
        })
        c.drawRoundRect(rect, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            strokeWidth = 1.2f
        })
        c.drawText(badge, rect.centerX(), rect.centerY() + 4f, bp)
    }

    private fun drawFooter(c: Canvas, note: String) {
        c.drawRect(0f, H - 36f, W.toFloat(), H.toFloat(), Paint().apply { color = FOOTER_BG })
        c.drawLine(0f, H - 36f, W.toFloat(), H - 36f, Paint().apply { color = BORDER; strokeWidth = 1.2f })
        val p = textPaint(10.5f, bold = false, color = SLATE, align = Paint.Align.CENTER)
        var s = note
        while (s.length > 20 && p.measureText(s) > W - 28f) s = s.dropLast(1)
        if (s != note) s = s.trimEnd() + "…"
        c.drawText(s, W / 2f, H - 14f, p)
    }

    private fun drawBorder(c: Canvas) {
        c.drawRect(0.75f, 0.75f, W - 0.75f, H - 0.75f, Paint().apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#94A3B8")
            strokeWidth = 1.5f
        })
    }

    /** Draws a crisp NCERT straight/elbow pointer line with a dot directly on the anatomical feature. */
    private fun leader(
        c: Canvas,
        dotX: Float,
        dotY: Float,
        labelX: Float,
        labelY: Float,
        label: String,
        alignRight: Boolean = labelX < dotX,
        subLabel: String? = null,
        dotColor: Int = INK
    ) {
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            strokeWidth = 1.35f
            style = Paint.Style.STROKE
        }
        val elbowX = if (alignRight) labelX + 10f else labelX - 10f
        val path = Path().apply {
            moveTo(dotX, dotY)
            if (kotlin.math.abs(dotY - labelY) > 6f) {
                val midX = if (alignRight) (elbowX + 12f).coerceAtMost(dotX) else (elbowX - 12f).coerceAtLeast(dotX)
                lineTo(midX, labelY)
            }
            lineTo(elbowX, labelY)
        }
        c.drawPath(path, lineP)
        c.drawCircle(dotX, dotY, 3.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        c.drawCircle(dotX, dotY, 2.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })

        val align = if (alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
        val tx = if (alignRight) labelX + 5f else labelX - 5f
        val tp = textPaint(11.3f, bold = true, color = INK, align = align)
        c.drawText(label, tx, labelY + 4f, tp)
        if (!subLabel.isNullOrBlank()) {
            c.drawText(subLabel, tx, labelY + 16f, textPaint(9.4f, color = MUTED, align = align))
        }
    }

    private fun arrow(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, colorHex: String, width: Float = 2.4f, headLen: Float = 9f) {
        val p = stroke(colorHex, width)
        c.drawLine(x1, y1, x2, y2, p)
        val ang = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val a1 = ang + PI * 0.80
        val a2 = ang - PI * 0.80
        val hp = Path().apply {
            moveTo(x2, y2)
            lineTo(x2 + (headLen * cos(a1)).toFloat(), y2 + (headLen * sin(a1)).toFloat())
            lineTo(x2 + (headLen * cos(a2)).toFloat(), y2 + (headLen * sin(a2)).toFloat())
            close()
        }
        c.drawPath(hp, fill(colorHex))
    }

    // ────────────────────────── 1. STOMATA ──────────────────────────
    private fun drawStomata(c: Canvas) {
        fun drawOneStoma(cx: Float, cy: Float, open: Boolean) {
            // Surrounding polygonal epidermal cells (6 subsidiary cells around guard cells)
            val epiFill = fill("#FEF9C3")
            val epiStroke = stroke("#A16207", 1.8f)
            val rxOuter = 112f
            val ryOuter = 104f
            for (i in 0 until 6) {
                val a0 = (i * 60 - 30) * PI / 180.0
                val a1 = ((i + 1) * 60 - 30) * PI / 180.0
                val am = (a0 + a1) / 2.0
                val p = Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx + (rxOuter * cos(a0)).toFloat(), cy + (ryOuter * sin(a0)).toFloat())
                    quadTo(
                        cx + ((rxOuter + 14f) * cos(am)).toFloat(),
                        cy + ((ryOuter + 14f) * sin(am)).toFloat(),
                        cx + (rxOuter * cos(a1)).toFloat(),
                        cy + (ryOuter * sin(a1)).toFloat()
                    )
                    close()
                }
                c.drawPath(p, epiFill)
                c.drawPath(p, epiStroke)
            }

            // Inner white clearing for pore
            c.drawOval(RectF(cx - 58f, cy - 72f, cx + 58f, cy + 72f), fill("#FFFFFF"))

            val gcFill = fill("#86EFAC")
            val gcOuter = stroke("#166534", 2.1f)
            val gcInnerThick = stroke("#14532D", 4.8f)
            val poreHalf = if (open) 18f else 2.2f
            val outerBulge = if (open) 60f else 44f

            // Left bean-shaped guard cell
            val leftGC = Path().apply {
                moveTo(cx, cy - 66f)
                cubicTo(cx - outerBulge * 1.1f, cy - 62f, cx - outerBulge * 1.1f, cy + 62f, cx, cy + 66f)
                cubicTo(cx - poreHalf * 1.15f, cy + 36f, cx - poreHalf * 1.15f, cy - 36f, cx, cy - 66f)
                close()
            }
            c.drawPath(leftGC, gcFill)
            c.drawPath(leftGC, gcOuter)

            // Right bean-shaped guard cell
            val rightGC = Path().apply {
                moveTo(cx, cy - 66f)
                cubicTo(cx + outerBulge * 1.1f, cy - 62f, cx + outerBulge * 1.1f, cy + 62f, cx, cy + 66f)
                cubicTo(cx + poreHalf * 1.15f, cy + 36f, cx + poreHalf * 1.15f, cy - 36f, cx, cy - 66f)
                close()
            }
            c.drawPath(rightGC, gcFill)
            c.drawPath(rightGC, gcOuter)

            // Thick inner cell wall
            val leftWall = Path().apply {
                moveTo(cx, cy - 62f)
                cubicTo(cx - poreHalf * 1.15f, cy - 34f, cx - poreHalf * 1.15f, cy + 34f, cx, cy + 62f)
            }
            val rightWall = Path().apply {
                moveTo(cx, cy - 62f)
                cubicTo(cx + poreHalf * 1.15f, cy - 34f, cx + poreHalf * 1.15f, cy + 34f, cx, cy + 62f)
            }
            c.drawPath(leftWall, gcInnerThick)
            c.drawPath(rightWall, gcInnerThick)

            // Stomatal pore cavity shading
            if (open) {
                val pore = Path().apply {
                    moveTo(cx, cy - 56f)
                    cubicTo(cx - poreHalf, cy - 28f, cx - poreHalf, cy + 28f, cx, cy + 56f)
                    cubicTo(cx + poreHalf, cy + 28f, cx + poreHalf, cy - 28f, cx, cy - 56f)
                    close()
                }
                c.drawPath(pore, fill("#E0F2FE"))
            }

            // Vacuole inside each guard cell
            val vOff = if (open) 34f else 22f
            val vRx = if (open) 11f else 5.5f
            c.drawOval(RectF(cx - vOff - vRx, cy - 28f, cx - vOff + vRx, cy + 24f), fill("#BAE6FD"))
            c.drawOval(RectF(cx - vOff - vRx, cy - 28f, cx - vOff + vRx, cy + 24f), stroke("#0284C7", 1.2f))
            c.drawOval(RectF(cx + vOff - vRx, cy - 28f, cx + vOff + vRx, cy + 24f), fill("#BAE6FD"))
            c.drawOval(RectF(cx + vOff - vRx, cy - 28f, cx + vOff + vRx, cy + 24f), stroke("#0284C7", 1.2f))

            // Nuclei
            val nOff = if (open) 34f else 22f
            c.drawCircle(cx - nOff, cy + 40f, 6.5f, fill("#7C3AED"))
            c.drawCircle(cx + nOff, cy + 40f, 6.5f, fill("#7C3AED"))

            // Chloroplasts (small dark green ovals)
            val chFill = fill("#15803D")
            val pts = if (open) {
                listOf(-38f to -40f, -46f to -14f, -48f to 14f, -26f to -46f, 38f to -40f, 46f to -14f, 48f to 14f, 26f to -46f)
            } else {
                listOf(-25f to -42f, -31f to -14f, -31f to 14f, 25f to -42f, 31f to -14f, 31f to 14f)
            }
            for ((dx, dy) in pts) {
                c.drawOval(RectF(cx + dx - 5.2f, cy + dy - 3.3f, cx + dx + 5.2f, cy + dy + 3.3f), chFill)
            }

            // Sub-caption
            val lbl = if (open) "(a) Open Stoma" else "(b) Closed Stoma"
            c.drawText(lbl, cx, cy + 134f, textPaint(13f, bold = true, color = Color.parseColor("#0F172A"), align = Paint.Align.CENTER))
            val sub = if (open) "(Guard cells turgid)" else "(Guard cells flaccid)"
            c.drawText(sub, cx, cy + 150f, textPaint(10.5f, color = MUTED, align = Paint.Align.CENTER))
        }

        // Subtle divider between (a) and (b)
        drawOneStoma(220f, 276f, open = true)
        drawOneStoma(508f, 276f, open = false)

        // Left labels on Open Stoma (100% real Android font, zero overlap)
        leader(c, 134f, 210f, 100f, 146f, "Epidermal Cell", alignRight = true)
        leader(c, 174f, 262f, 100f, 214f, "Chloroplast", alignRight = true)
        leader(c, 165f, 290f, 100f, 276f, "Guard Cell", alignRight = true, subLabel = "(Thin outer wall)")
        leader(c, 186f, 286f, 100f, 338f, "Vacuole", alignRight = true)
        leader(c, 186f, 316f, 100f, 392f, "Nucleus", alignRight = true)

        // Top / center labels pointing cleanly to Open Stoma pore & thick inner wall
        leader(c, 220f, 258f, 326f, 126f, "Stomatal Pore", alignRight = false, subLabel = "(Open)")
        leader(c, 236f, 292f, 326f, 172f, "Thick Inner Wall", alignRight = false)

        // Right labels on Closed Stoma
        leader(c, 508f, 272f, 616f, 200f, "Closed Pore", alignRight = false)
        leader(c, 545f, 264f, 616f, 264f, "Guard Cell", alignRight = false, subLabel = "(Flaccid)")
        leader(c, 594f, 312f, 616f, 336f, "Epidermal Cell", alignRight = false)
        leader(c, 530f, 316f, 616f, 396f, "Nucleus", alignRight = false)
    }

    // ────────────────────────── 2. PLANT CELL ──────────────────────────
    private fun drawPlantCell(c: Canvas) {
        val cx = 360f
        val cy = 274f
        fun hex(rx: Float, ry: Float): Path {
            val p = Path()
            val pts = listOf(
                cx - rx * 0.58f to cy - ry,
                cx + rx * 0.58f to cy - ry,
                cx + rx to cy - ry * 0.30f,
                cx + rx to cy + ry * 0.30f,
                cx + rx * 0.58f to cy + ry,
                cx - rx * 0.58f to cy + ry,
                cx - rx to cy + ry * 0.30f,
                cx - rx to cy - ry * 0.30f
            )
            p.moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) p.lineTo(pts[i].first, pts[i].second)
            p.close()
            return p
        }
        // Cell wall (outer green octagon)
        c.drawPath(hex(168f, 152f), fill("#15803D"))
        c.drawPath(hex(168f, 152f), stroke("#14532D", 2.5f))
        // Cell membrane
        c.drawPath(hex(152f, 136f), fill("#FEF08A"))
        c.drawPath(hex(152f, 136f), stroke("#CA8A04", 2f))
        // Cytoplasm
        c.drawPath(hex(146f, 130f), fill("#DCFCE7"))

        // Large central vacuole
        val vac = Path().apply {
            addRoundRect(RectF(cx - 108f, cy - 42f, cx + 46f, cy + 92f), 42f, 42f, Path.Direction.CW)
        }
        c.drawPath(vac, fill("#BAE6FD"))
        c.drawPath(vac, stroke("#0284C7", 2f))
        c.drawText("Cell Sap", cx - 31f, cy + 30f, textPaint(10.5f, color = Color.parseColor("#0369A1"), align = Paint.Align.CENTER))

        // Nucleus & nucleolus (top right inside cytoplasm)
        val nx = cx + 62f; val ny = cy - 66f
        c.drawCircle(nx, ny, 38f, fill("#C4B5FD"))
        c.drawCircle(nx, ny, 38f, stroke("#5B21B6", 2.2f))
        c.drawCircle(nx + 4f, ny - 2f, 13f, fill("#6D28D9"))

        // Rough ER arcs around nucleus
        val erP = stroke("#4C1D95", 2.2f)
        for (r in listOf(46f, 54f)) {
            c.drawArc(RectF(nx - r, ny - r, nx + r, ny + r), 120f, 105f, false, erP)
        }

        // Chloroplasts (3)
        fun drawChloro(x: Float, y: Float, rot: Float) {
            c.save(); c.translate(x, y); c.rotate(rot)
            c.drawOval(RectF(-24f, -12f, 24f, 12f), fill("#22C55E"))
            c.drawOval(RectF(-24f, -12f, 24f, 12f), stroke("#14532D", 1.6f))
            for (gx in listOf(-12f, 0f, 12f)) {
                c.drawLine(gx, -7f, gx, 7f, stroke("#14532D", 2.4f))
            }
            c.restore()
        }
        drawChloro(cx - 86f, cy - 82f, -18f)
        drawChloro(cx + 96f, cy + 28f, 40f)
        drawChloro(cx - 72f, cy + 106f, 8f)

        // Mitochondria (2)
        fun drawMito(x: Float, y: Float, rot: Float) {
            c.save(); c.translate(x, y); c.rotate(rot)
            c.drawOval(RectF(-22f, -11f, 22f, 11f), fill("#FCA5A5"))
            c.drawOval(RectF(-22f, -11f, 22f, 11f), stroke("#991B1B", 1.6f))
            val cr = Path().apply {
                moveTo(-15f, 0f); lineTo(-10f, -6f); lineTo(-4f, 6f); lineTo(2f, -6f); lineTo(8f, 6f); lineTo(14f, -2f)
            }
            c.drawPath(cr, stroke("#991B1B", 1.4f))
            c.restore()
        }
        drawMito(cx - 26f, cy - 92f, 12f)
        drawMito(cx + 78f, cy + 84f, -25f)

        // Golgi Apparatus
        val gx = cx + 96f; val gy = cy - 12f
        val gp = stroke("#EA580C", 3.2f)
        for (dy in listOf(-10f, -3f, 4f, 11f)) {
            c.drawArc(RectF(gx - 22f, gy + dy - 6f, gx + 22f, gy + dy + 6f), 195f, 150f, false, gp)
        }

        // Left Labels
        leader(c, cx - 158f, cy - 60f, 160f, 120f, "Cell Wall", alignRight = true)
        leader(c, cx - 148f, cy - 28f, 160f, 174f, "Cell Membrane", alignRight = true)
        leader(c, cx - 86f, cy - 82f, 160f, 228f, "Chloroplast", alignRight = true)
        leader(c, cx - 80f, cy + 20f, 160f, 286f, "Large Vacuole", alignRight = true)
        leader(c, cx - 124f, cy + 72f, 160f, 344f, "Cytoplasm", alignRight = true)
        leader(c, cx - 26f, cy - 92f, 160f, 400f, "Mitochondrion", alignRight = true)

        // Right Labels
        leader(c, nx + 24f, ny - 22f, 562f, 134f, "Nucleus", alignRight = false)
        leader(c, nx + 10f, ny - 2f, 562f, 190f, "Nucleolus", alignRight = false)
        leader(c, nx - 44f, ny + 26f, 562f, 246f, "Endoplasmic Reticulum", alignRight = false)
        leader(c, gx + 14f, gy, 562f, 304f, "Golgi Apparatus", alignRight = false)
        leader(c, cx + 104f, cy + 32f, 562f, 360f, "Chloroplast", alignRight = false)
        leader(c, cx + 78f, cy + 84f, 562f, 412f, "Mitochondrion", alignRight = false)
    }

    // ────────────────────────── 3. ANIMAL CELL ──────────────────────────
    private fun drawAnimalCell(c: Canvas) {
        val cx = 360f; val cy = 274f
        val body = RectF(cx - 160f, cy - 142f, cx + 160f, cy + 142f)
        c.drawOval(body, fill("#FEF3C7"))
        c.drawOval(body, stroke("#B45309", 3.2f))
        c.drawOval(RectF(cx - 152f, cy - 134f, cx + 152f, cy + 134f), fill("#FFFBEB"))

        // Nucleus + Nucleolus
        c.drawCircle(cx, cy - 8f, 48f, fill("#DDD6FE"))
        c.drawCircle(cx, cy - 8f, 48f, stroke("#5B21B6", 2.4f))
        c.drawCircle(cx + 6f, cy - 12f, 16f, fill("#6D28D9"))

        // Rough ER folds with tiny ribosomes
        val erStroke = stroke("#4F46E5", 2.6f)
        val riboFill = fill("#1E293B")
        for (r in listOf(58f, 68f, 78f)) {
            c.drawArc(RectF(cx - r, cy - 8f - r, cx + r, cy - 8f + r), 145f, 110f, false, erStroke)
            for (deg in listOf(160, 185, 210, 235)) {
                val rad = deg * PI / 180.0
                c.drawCircle(cx + (r * cos(rad)).toFloat(), cy - 8f + (r * sin(rad)).toFloat(), 2.2f, riboFill)
            }
        }

        // Mitochondria (2)
        fun mito(x: Float, y: Float, rot: Float) {
            c.save(); c.translate(x, y); c.rotate(rot)
            c.drawOval(RectF(-26f, -13f, 26f, 13f), fill("#FCA5A5"))
            c.drawOval(RectF(-26f, -13f, 26f, 13f), stroke("#991B1B", 1.8f))
            val cr = Path().apply {
                moveTo(-18f, 0f); lineTo(-12f, -7f); lineTo(-5f, 7f); lineTo(2f, -7f); lineTo(9f, 7f); lineTo(16f, -2f)
            }
            c.drawPath(cr, stroke("#991B1B", 1.5f))
            c.restore()
        }
        mito(cx + 88f, cy - 64f, 30f)
        mito(cx - 72f, cy + 78f, -20f)

        // Golgi body
        val gx = cx + 82f; val gy = cy + 44f
        for (dy in listOf(-12f, -4f, 4f, 12f)) {
            c.drawArc(RectF(gx - 28f, gy + dy - 7f, gx + 28f, gy + dy + 7f), 195f, 150f, false, stroke("#EA580C", 3.4f))
        }

        // Lysosomes (2)
        c.drawCircle(cx - 98f, cy + 32f, 13f, fill("#A7F3D0"))
        c.drawCircle(cx - 98f, cy + 32f, 13f, stroke("#047857", 1.7f))
        c.drawCircle(cx + 22f, cy + 92f, 11f, fill("#A7F3D0"))
        c.drawCircle(cx + 22f, cy + 92f, 11f, stroke("#047857", 1.7f))

        // Centrosome (centrioles pair)
        c.drawCircle(cx + 12f, cy - 92f, 14f, fill("#FDE68A"))
        c.drawRect(cx + 4f, cy - 100f, cx + 10f, cy - 84f, fill("#D97706"))
        c.drawRect(cx + 12f, cy - 96f, cx + 22f, cy - 89f, fill("#D97706"))

        // Small vacuole
        c.drawCircle(cx - 32f, cy - 98f, 12f, fill("#BAE6FD"))
        c.drawCircle(cx - 32f, cy - 98f, 12f, stroke("#0284C7", 1.5f))

        // Free ribosomes dots
        for ((rx, ry) in listOf(-112f to -44f, -104f to -14f, 52f to 96f, 118f to 0f, -20f to 102f)) {
            c.drawCircle(cx + rx, cy + ry, 2.6f, riboFill)
        }

        // Left Labels
        leader(c, cx - 150f, cy - 52f, 156f, 124f, "Plasma Membrane", alignRight = true)
        leader(c, cx - 32f, cy - 98f, 156f, 178f, "Small Vacuole", alignRight = true)
        leader(c, cx - 72f, cy - 34f, 156f, 232f, "Rough ER", alignRight = true)
        leader(c, cx - 98f, cy + 32f, 156f, 290f, "Lysosome", alignRight = true)
        leader(c, cx - 72f, cy + 78f, 156f, 348f, "Mitochondrion", alignRight = true)
        leader(c, cx - 112f, cy - 44f, 156f, 404f, "Ribosomes", alignRight = true)

        // Right Labels
        leader(c, cx + 18f, cy - 92f, 566f, 126f, "Centrosome", alignRight = false)
        leader(c, cx + 88f, cy - 64f, 566f, 182f, "Mitochondrion", alignRight = false)
        leader(c, cx + 36f, cy - 28f, 566f, 238f, "Nucleus", alignRight = false)
        leader(c, cx + 14f, cy - 12f, 566f, 294f, "Nucleolus", alignRight = false)
        leader(c, gx + 20f, gy, 566f, 350f, "Golgi Body", alignRight = false)
        leader(c, cx + 114f, cy + 72f, 566f, 406f, "Cytoplasm", alignRight = false)
    }

    // ────────────────────────── 4. HUMAN HEART ──────────────────────────
    private fun drawHumanHeart(c: Canvas) {
        val cx = 360f; val cy = 286f

        // Major blood vessels behind/above chambers
        // Vena Cava (left on diagram = anatomical right side, blue)
        c.drawRoundRect(RectF(cx - 102f, cy - 170f, cx - 68f, cy - 60f), 8f, 8f, fill("#93C5FD"))
        c.drawRoundRect(RectF(cx - 102f, cy - 170f, cx - 68f, cy - 60f), 8f, 8f, stroke("#1D4ED8", 2f))
        // Inferior Vena Cava
        c.drawRoundRect(RectF(cx - 98f, cy + 60f, cx - 68f, cy + 165f), 8f, 8f, fill("#93C5FD"))
        c.drawRoundRect(RectF(cx - 98f, cy + 60f, cx - 68f, cy + 165f), 8f, 8f, stroke("#1D4ED8", 2f))
        // Aorta arch (red)
        val aorta = Path().apply {
            addArc(RectF(cx - 46f, cy - 182f, cx + 62f, cy - 76f), 180f, 180f)
        }
        c.drawPath(aorta, stroke("#DC2626", 26f))
        c.drawPath(aorta, stroke("#FCA5A5", 21f))
        // Pulmonary Artery (blue T-branch)
        c.drawRoundRect(RectF(cx - 32f, cy - 146f, cx + 2f, cy - 52f), 6f, 6f, fill("#60A5FA"))
        c.drawRoundRect(RectF(cx - 32f, cy - 146f, cx + 2f, cy - 52f), 6f, 6f, stroke("#1D4ED8", 1.8f))
        // Pulmonary Veins (red entering Left Atrium on right side)
        c.drawRoundRect(RectF(cx + 84f, cy - 68f, cx + 150f, cy - 42f), 6f, 6f, fill("#FCA5A5"))
        c.drawRoundRect(RectF(cx + 84f, cy - 68f, cx + 150f, cy - 42f), 6f, 6f, stroke("#B91C1C", 1.8f))

        // Heart outer muscular contour
        val outer = Path().apply {
            moveTo(cx, cy - 92f)
            cubicTo(cx - 135f, cy - 108f, cx - 145f, cy + 56f, cx + 8f, cy + 148f)
            cubicTo(cx + 146f, cy + 62f, cx + 142f, cy - 106f, cx, cy - 92f)
            close()
        }
        c.drawPath(outer, fill("#FECACA"))
        c.drawPath(outer, stroke("#7F1D1D", 3.2f))

        // 4 Chambers: RA (top-left blue), RV (bottom-left blue), LA (top-right red), LV (bottom-right red)
        val ra = RectF(cx - 104f, cy - 78f, cx - 12f, cy - 6f)
        val rv = RectF(cx - 98f, cy + 10f, cx - 12f, cy + 112f)
        val la = RectF(cx + 12f, cy - 78f, cx + 104f, cy - 6f)
        val lv = RectF(cx + 12f, cy + 10f, cx + 100f, cy + 116f)

        c.drawRoundRect(ra, 26f, 26f, fill("#BFDBFE"))
        c.drawRoundRect(ra, 26f, 26f, stroke("#1D4ED8", 2f))
        c.drawRoundRect(rv, 28f, 34f, fill("#93C5FD"))
        c.drawRoundRect(rv, 28f, 34f, stroke("#1D4ED8", 2f))

        c.drawRoundRect(la, 26f, 26f, fill("#FECACA"))
        c.drawRoundRect(la, 26f, 26f, stroke("#B91C1C", 2f))
        c.drawRoundRect(lv, 28f, 34f, fill("#FCA5A5"))
        c.drawRoundRect(lv, 28f, 34f, stroke("#991B1B", 3.5f)) // thicker left ventricular wall

        // Septum
        c.drawRoundRect(RectF(cx - 10f, cy - 72f, cx + 10f, cy + 124f), 6f, 6f, fill("#F87171"))
        c.drawRoundRect(RectF(cx - 10f, cy - 72f, cx + 10f, cy + 124f), 6f, 6f, stroke("#7F1D1D", 1.8f))

        // Valves (white flaps between atria & ventricles)
        c.drawLine(cx - 72f, cy + 2f, cx - 44f, cy + 12f, stroke("#0F172A", 3f))
        c.drawLine(cx + 44f, cy + 12f, cx + 72f, cy + 2f, stroke("#0F172A", 3f))

        // Chamber initials
        c.drawText("RA", ra.centerX(), ra.centerY() + 5f, textPaint(13f, bold = true, color = Color.parseColor("#1E3A8A"), align = Paint.Align.CENTER))
        c.drawText("RV", rv.centerX(), rv.centerY() + 5f, textPaint(13f, bold = true, color = Color.parseColor("#1E3A8A"), align = Paint.Align.CENTER))
        c.drawText("LA", la.centerX(), la.centerY() + 5f, textPaint(13f, bold = true, color = Color.parseColor("#7F1D1D"), align = Paint.Align.CENTER))
        c.drawText("LV", lv.centerX(), lv.centerY() + 5f, textPaint(13f, bold = true, color = Color.parseColor("#7F1D1D"), align = Paint.Align.CENTER))

        // Blood flow arrows
        arrow(c, cx - 85f, cy - 156f, cx - 85f, cy - 100f, "#1D4ED8", 2.6f)
        arrow(c, cx - 56f, cy - 22f, cx - 56f, cy + 28f, "#1D4ED8", 2.4f)
        arrow(c, cx - 15f, cy - 90f, cx - 15f, cy - 138f, "#1D4ED8", 2.4f)
        arrow(c, cx + 144f, cy - 55f, cx + 108f, cy - 55f, "#B91C1C", 2.4f)
        arrow(c, cx + 56f, cy - 22f, cx + 56f, cy + 28f, "#B91C1C", 2.4f)
        arrow(c, cx + 16f, cy - 166f, cx + 42f, cy - 154f, "#B91C1C", 2.4f)

        // Left Labels (anatomical right = deoxygenated blue side)
        leader(c, cx - 86f, cy - 130f, 178f, 134f, "Vena Cava", alignRight = true, subLabel = "(Superior)")
        leader(c, cx - 22f, cy - 122f, 178f, 190f, "Pulmonary Artery", alignRight = true, subLabel = "(To lungs)")
        leader(c, cx - 96f, cy - 42f, 178f, 250f, "Right Atrium", alignRight = true)
        leader(c, cx - 58f, cy + 8f, 178f, 306f, "Tricuspid Valve", alignRight = true)
        leader(c, cx - 90f, cy + 62f, 178f, 362f, "Right Ventricle", alignRight = true)
        leader(c, cx - 84f, cy + 142f, 178f, 418f, "Inferior Vena Cava", alignRight = true)

        // Right Labels (anatomical left = oxygenated red side)
        leader(c, cx + 38f, cy - 164f, 548f, 134f, "Aorta", alignRight = false, subLabel = "(To body)")
        leader(c, cx + 132f, cy - 55f, 548f, 200f, "Pulmonary Vein", alignRight = false, subLabel = "(From lungs)")
        leader(c, cx + 96f, cy - 38f, 548f, 258f, "Left Atrium", alignRight = false)
        leader(c, cx + 58f, cy + 8f, 548f, 314f, "Bicuspid Valve", alignRight = false)
        leader(c, cx + 92f, cy + 68f, 548f, 368f, "Left Ventricle", alignRight = false)
        leader(c, cx + 2f, cy + 102f, 548f, 422f, "Septum", alignRight = false, subLabel = "(Dividing wall)")
    }

    // ────────────────────────── 5. NEURON ──────────────────────────
    private fun drawNeuron(c: Canvas) {
        val sx = 176f; val sy = 264f

        // Long axon core
        c.drawRect(sx + 28f, sy - 6f, 566f, sy + 6f, fill("#FDE68A"))
        c.drawLine(sx + 28f, sy - 6f, 566f, sy - 6f, stroke("#92400E", 1.8f))
        c.drawLine(sx + 28f, sy + 6f, 566f, sy + 6f, stroke("#92400E", 1.8f))

        // Myelin sheath segments (4)
        val segs = listOf(248f to 312f, 326f to 390f, 404f to 468f, 482f to 546f)
        for ((x0, x1) in segs) {
            c.drawRoundRect(RectF(x0, sy - 19f, x1, sy + 19f), 14f, 14f, fill("#93C5FD"))
            c.drawRoundRect(RectF(x0, sy - 19f, x1, sy + 19f), 14f, 14f, stroke("#1D4ED8", 2f))
            // Schwann cell nucleus bump
            c.drawOval(RectF((x0 + x1) / 2f - 7f, sy - 15f, (x0 + x1) / 2f + 7f, sy - 9f), fill("#1E3A8A"))
        }

        // Axon terminals (branched synaptic knobs)
        val branchP = stroke("#92400E", 2.4f)
        val knobFill = fill("#F59E0B")
        val ends = listOf(
            628f to sy - 64f, 646f to sy - 26f, 650f to sy + 8f, 638f to sy + 44f, 616f to sy + 74f
        )
        for ((ex, ey) in ends) {
            val bp = Path().apply {
                moveTo(564f, sy)
                quadTo(598f, (sy + ey) / 2f, ex, ey)
            }
            c.drawPath(bp, branchP)
            c.drawCircle(ex, ey, 5.5f, knobFill)
            c.drawCircle(ex, ey, 5.5f, stroke("#92400E", 1.5f))
        }

        // Star-shaped Cell Body (Cyton) + branching Dendrites
        val denAngles = listOf(125.0, 155.0, 185.0, 215.0, 245.0, 80.0, 285.0)
        for (deg in denAngles) {
            val rad = deg * PI / 180.0
            val x1 = sx + (46f * cos(rad)).toFloat()
            val y1 = sy + (46f * sin(rad)).toFloat()
            val x2 = sx + (92f * cos(rad)).toFloat()
            val y2 = sy + (92f * sin(rad)).toFloat()
            c.drawLine(x1, y1, x2, y2, stroke("#6D28D9", 3.2f))
            val rA = rad + 0.36; val rB = rad - 0.36
            c.drawLine(x2, y2, x2 + (24f * cos(rA)).toFloat(), y2 + (24f * sin(rA)).toFloat(), stroke("#6D28D9", 2.0f))
            c.drawLine(x2, y2, x2 + (22f * cos(rB)).toFloat(), y2 + (22f * sin(rB)).toFloat(), stroke("#6D28D9", 2.0f))
        }
        val soma = Path()
        for (i in 0 until 14) {
            val ang = i * (2 * PI / 14.0)
            val rad = if (i % 2 == 0) 56f else 39f
            val px = sx + (rad * cos(ang)).toFloat()
            val py = sy + (rad * sin(ang)).toFloat()
            if (i == 0) soma.moveTo(px, py) else soma.lineTo(px, py)
        }
        soma.close()
        c.drawPath(soma, fill("#DDD6FE"))
        c.drawPath(soma, stroke("#5B21B6", 2.4f))

        // Nucleus
        c.drawCircle(sx, sy, 20f, fill("#7C3AED"))
        c.drawCircle(sx + 4f, sy - 4f, 6f, fill("#EDE9FE"))

        // Direction of nerve impulse arrow
        arrow(c, 224f, 408f, 542f, 408f, "#059669", 2.6f, 11f)
        c.drawText("Direction of Nerve Impulse", 383f, 428f, textPaint(11.5f, bold = true, color = Color.parseColor("#047857"), align = Paint.Align.CENTER))

        // Clean Labels (Top & Bottom)
        leader(c, 92f, 212f, 128f, 122f, "Dendrites", alignRight = true)
        leader(c, sx + 12f, sy - 40f, 240f, 118f, "Cell Body (Cyton)", alignRight = false)
        leader(c, 358f, sy - 14f, 384f, 162f, "Schwann Cell", alignRight = false)
        leader(c, 436f, sy - 19f, 462f, 118f, "Myelin Sheath", alignRight = false)
        leader(c, 628f, sy - 64f, 610f, 134f, "Axon Terminals", alignRight = true, subLabel = "(Synaptic knobs)")

        leader(c, sx, sy + 14f, 148f, 382f, "Nucleus", alignRight = true)
        leader(c, 280f, sy + 6f, 250f, 354f, "Axon", alignRight = true)
        leader(c, 397f, sy + 4f, 412f, 354f, "Node of Ranvier", alignRight = false)
    }

    // ────────────────────────── 6. NEPHRON ──────────────────────────
    private fun drawNephron(c: Canvas) {
        // Bowman's capsule (cup shape at left)
        val bcX = 216f; val bcY = 186f
        val cup = Path().apply {
            addArc(RectF(bcX - 42f, bcY - 42f, bcX + 42f, bcY + 42f), -135f, 270f)
        }
        c.drawPath(cup, fill("#FEF3C7"))
        c.drawPath(cup, stroke("#B45309", 4.2f))

        // Glomerulus capillary knot (red)
        val glP = stroke("#DC2626", 3.2f)
        c.drawCircle(bcX - 2f, bcY, 22f, fill("#FECACA"))
        for (dy in listOf(-10f, 0f, 10f)) {
            c.drawArc(RectF(bcX - 18f, bcY + dy - 7f, bcX + 14f, bcY + dy + 7f), 0f, 180f, false, glP)
        }
        // Afferent (wider) & Efferent arterioles
        c.drawLine(134f, bcY - 16f, bcX - 16f, bcY - 10f, stroke("#DC2626", 6f))
        c.drawLine(134f, bcY + 18f, bcX - 16f, bcY + 12f, stroke("#EF4444", 3.5f))
        arrow(c, 132f, bcY - 16f, 168f, bcY - 14f, "#991B1B", 2f, 7f)

        // Renal tubule continuous path: PCT -> Loop of Henle -> DCT -> Collecting Duct
        val tubule = Path().apply {
            moveTo(bcX + 40f, bcY)
            // PCT curves
            cubicTo(290f, 134f, 314f, 222f, 344f, 174f)
            cubicTo(362f, 146f, 378f, 198f, 370f, 240f)
            // Descending limb of Loop of Henle
            lineTo(370f, 396f)
            // Hairpin bend
            arcTo(RectF(370f, 380f, 418f, 424f), 180f, -180f)
            // Ascending limb
            lineTo(418f, 224f)
            // DCT curves
            cubicTo(426f, 148f, 460f, 222f, 488f, 172f)
            lineTo(526f, 172f)
        }
        c.drawPath(tubule, stroke("#D97706", 18f))
        c.drawPath(tubule, stroke("#FDE68A", 13f))

        // Collecting duct (vertical tube at right)
        c.drawRoundRect(RectF(522f, 120f, 548f, 434f), 8f, 8f, fill("#FED7AA"))
        c.drawRoundRect(RectF(522f, 120f, 548f, 434f), 8f, 8f, stroke("#C2410C", 2.4f))
        // Side stub branches from other nephrons
        c.drawLine(502f, 246f, 522f, 246f, stroke("#C2410C", 6f))
        c.drawLine(502f, 336f, 522f, 336f, stroke("#C2410C", 6f))
        arrow(c, 535f, 392f, 535f, 426f, "#9A3412", 2.2f, 7f)

        // Labels
        leader(c, 150f, bcY - 16f, 126f, 128f, "Afferent Arteriole", alignRight = true)
        leader(c, bcX - 4f, bcY - 4f, 126f, 186f, "Glomerulus", alignRight = true)
        leader(c, 150f, bcY + 18f, 126f, 244f, "Efferent Arteriole", alignRight = true)
        leader(c, bcX + 26f, bcY + 34f, 200f, 314f, "Bowman's Capsule", alignRight = true)
        leader(c, 370f, 356f, 272f, 386f, "Loop of Henle", alignRight = true, subLabel = "(U-shaped tubule)")

        leader(c, 314f, 168f, 334f, 108f, "PCT", alignRight = false, subLabel = "(Proximal tubule)")
        leader(c, 462f, 178f, 474f, 114f, "DCT", alignRight = false, subLabel = "(Distal tubule)")
        leader(c, 548f, 250f, 594f, 250f, "Collecting Duct", alignRight = false)
        leader(c, 548f, 412f, 594f, 412f, "Urine to Ureter", alignRight = false)
    }

    // ────────────────────────── 7. BOHR ATOM ──────────────────────────
    private fun drawBohrAtom(c: Canvas, el: BohrElementSpec) {
        val cx = 360f; val cy = 276f
        val shellCount = el.shells.size
        val maxR = 160f
        val stepR = (maxR - 44f) / shellCount.coerceAtLeast(1)
        val shellNames = listOf("K", "L", "M", "N")

        // Electron shells
        for (i in el.shells.indices) {
            val r = 56f + i * stepR
            c.drawCircle(cx, cy, r, stroke("#475569", 1.8f))
            // Shell letter badge at bottom right
            val a = (38 * PI / 180.0)
            val lx = cx + (r * cos(a)).toFloat()
            val ly = cy + (r * sin(a)).toFloat()
            c.drawCircle(lx, ly, 10f, fill("#FFFFFF"))
            c.drawText(shellNames[i], lx, ly + 4f, textPaint(10.5f, bold = true, color = Color.parseColor("#334155"), align = Paint.Align.CENTER))

            // Draw electrons symmetrically
            val n = el.shells[i]
            for (k in 0 until n) {
                val ea = -PI / 2.0 + (2.0 * PI * k / n)
                val ex = cx + (r * cos(ea)).toFloat()
                val ey = cy + (r * sin(ea)).toFloat()
                c.drawCircle(ex, ey, 7.2f, fill("#2563EB"))
                c.drawCircle(ex, ey, 7.2f, stroke("#1E3A8A", 1.4f))
                c.drawText("−", ex, ey + 3.5f, textPaint(10f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
            }
        }

        // Central nucleus
        c.drawCircle(cx, cy, 34f, fill("#FEE2E2"))
        c.drawCircle(cx, cy, 34f, stroke("#B91C1C", 2.4f))
        c.drawText(el.symbol, cx, cy - 2f, textPaint(15f, bold = true, color = Color.parseColor("#7F1D1D"), align = Paint.Align.CENTER))
        c.drawText("${el.atomicNumber}p⁺  ${el.neutrons}n⁰", cx, cy + 14f, textPaint(9.5f, bold = true, color = Color.parseColor("#991B1B"), align = Paint.Align.CENTER))

        // Left & Right Legend / Pointer labels
        leader(c, cx - 28f, cy - 10f, 168f, 176f, "Nucleus", alignRight = true, subLabel = "(${el.atomicNumber} protons, ${el.neutrons} neutrons)")
        leader(c, cx - 56f, cy + 2f, 168f, 286f, "K Shell (n = 1)", alignRight = true, subLabel = "${el.shells[0]} electron${if (el.shells[0] == 1) "" else "s"}")
        if (shellCount >= 2) {
            val rL = 56f + stepR
            leader(c, cx - rL * 0.85f, cy + rL * 0.52f, 168f, 374f, "L Shell (n = 2)", alignRight = true, subLabel = "${el.shells[1]} electrons")
        }

        val outerR = 56f + (shellCount - 1) * stepR
        leader(c, cx, cy - outerR, 548f, 134f, "Electron (e⁻)", alignRight = false, subLabel = "Negative charge")
        leader(c, cx + outerR, cy, 548f, 250f, "Valence Shell", alignRight = false, subLabel = "${el.shells.last()} valence e⁻")
        if (shellCount >= 3) {
            val rM = 56f + 2 * stepR
            leader(c, cx + rM * 0.72f, cy + rM * 0.69f, 548f, 368f, "M Shell (n = 3)", alignRight = false, subLabel = "${el.shells[2]} electrons")
        }
    }

    // ────────────────────────── 8. PHOTOSYNTHESIS ──────────────────────────
    private fun drawPhotosynthesis(c: Canvas) {
        // Sky tint & soil band
        c.drawRect(8f, 55f, W - 8f, 392f, fill("#F0F9FF"))
        c.drawRect(8f, 392f, W - 8f, H - 36f, fill("#D6B588"))
        c.drawLine(8f, 392f, W - 8f, 392f, stroke("#78350F", 2.2f))

        // Sun at top-left
        c.drawCircle(116f, 128f, 34f, fill("#FDE047"))
        c.drawCircle(116f, 128f, 34f, stroke("#CA8A04", 2.2f))
        for (d in 0 until 12) {
            val a = d * 30 * PI / 180.0
            c.drawLine(
                116f + (40f * cos(a)).toFloat(), 128f + (40f * sin(a)).toFloat(),
                116f + (50f * cos(a)).toFloat(), 128f + (50f * sin(a)).toFloat(),
                stroke("#EAB308", 2.4f)
            )
        }
        arrow(c, 160f, 152f, 274f, 212f, "#CA8A04", 3f, 10f)
        c.drawText("Sunlight", 214f, 162f, textPaint(12f, bold = true, color = Color.parseColor("#854D0E"), align = Paint.Align.CENTER))
        c.drawText("(Light Energy)", 214f, 176f, textPaint(10f, color = Color.parseColor("#854D0E"), align = Paint.Align.CENTER))

        // Plant stem & roots
        c.drawRoundRect(RectF(352f, 162f, 368f, 396f), 6f, 6f, fill("#15803D"))
        val rootP = stroke("#78350F", 2.6f)
        for ((rx, ry) in listOf(302f to 448f, 330f to 464f, 360f to 468f, 390f to 462f, 420f to 448f)) {
            val rp = Path().apply { moveTo(360f, 394f); quadTo((360f + rx) / 2f, 422f, rx, ry) }
            c.drawPath(rp, rootP)
        }

        // Broad leaves
        fun leaf(x: Float, y: Float, right: Boolean, scale: Float = 1f) {
            val s = if (right) 1f else -1f
            val p = Path().apply {
                moveTo(x, y)
                cubicTo(x + s * 46f * scale, y - 56f * scale, x + s * 116f * scale, y - 42f * scale, x + s * 134f * scale, y - 8f * scale)
                cubicTo(x + s * 102f * scale, y + 36f * scale, x + s * 42f * scale, y + 34f * scale, x, y)
                close()
            }
            c.drawPath(p, fill("#22C55E"))
            c.drawPath(p, stroke("#14532D", 2.2f))
            c.drawLine(x, y, x + s * 118f * scale, y - 8f * scale, stroke("#14532D", 1.6f))
        }
        leaf(352f, 240f, right = false, scale = 1.05f)
        leaf(368f, 224f, right = true, scale = 1.1f)
        leaf(352f, 316f, right = false, scale = 0.85f)
        leaf(368f, 312f, right = true, scale = 0.88f)
        // Top flower bud
        c.drawCircle(360f, 150f, 18f, fill("#FDE047"))
        c.drawCircle(360f, 150f, 18f, stroke("#B45309", 1.8f))

        // CO2 arrow IN (left)
        arrow(c, 108f, 276f, 224f, 256f, "#475569", 3f, 10f)
        c.drawText("Carbon Dioxide (CO₂)", 108f, 260f, textPaint(11.5f, bold = true, color = INK))
        c.drawText("Enters via stomata", 108f, 294f, textPaint(9.8f, color = MUTED))

        // O2 arrow OUT (right top)
        arrow(c, 492f, 198f, 594f, 156f, "#0284C7", 3f, 10f)
        c.drawText("Oxygen (O₂)", 556f, 136f, textPaint(12f, bold = true, color = Color.parseColor("#0369A1"), align = Paint.Align.CENTER))
        c.drawText("Released into air", 556f, 150f, textPaint(9.8f, color = MUTED, align = Paint.Align.CENTER))

        // Glucose formed arrow (right mid)
        arrow(c, 488f, 292f, 578f, 292f, "#EA580C", 3f, 10f)
        c.drawText("Glucose (C₆H₁₂O₆)", 584f, 286f, textPaint(11.5f, bold = true, color = Color.parseColor("#9A3412")))
        c.drawText("Stored as starch", 584f, 302f, textPaint(9.8f, color = MUTED))

        // Water & Minerals arrow UP (roots)
        arrow(c, 286f, 444f, 344f, 404f, "#0284C7", 2.8f, 9f)
        arrow(c, 360f, 384f, 360f, 336f, "#0284C7", 2.4f, 8f)
        c.drawText("Water (H₂O) & Minerals", 118f, 442f, textPaint(11.5f, bold = true, color = Color.parseColor("#0C4A6E")))
        c.drawText("Absorbed by roots", 118f, 458f, textPaint(9.8f, color = Color.parseColor("#451A03")))

        leader(c, 434f, 224f, 540f, 228f, "Chlorophyll", alignRight = false, subLabel = "(In leaf chloroplasts)")
        leader(c, 402f, 444f, 520f, 444f, "Roots & Xylem", alignRight = false)
    }

    // ────────────────────────── 9. WATER CYCLE ──────────────────────────
    private fun drawWaterCycle(c: Canvas) {
        // Sky
        c.drawRect(8f, 55f, W - 8f, 356f, fill("#E0F2FE"))
        // Sun
        c.drawCircle(104f, 118f, 32f, fill("#FDE047"))
        c.drawCircle(104f, 118f, 32f, stroke("#CA8A04", 2.2f))
        c.drawText("Sun", 104f, 122f, textPaint(11f, bold = true, color = Color.parseColor("#854D0E"), align = Paint.Align.CENTER))

        // Mountains (right)
        val mtn = Path().apply {
            moveTo(398f, 356f); lineTo(506f, 206f); lineTo(582f, 284f); lineTo(648f, 182f); lineTo(712f, 356f); close()
        }
        c.drawPath(mtn, fill("#94A3B8"))
        c.drawPath(mtn, stroke("#475569", 2f))
        // Snow caps
        val snow = Path().apply { moveTo(482f, 240f); lineTo(506f, 206f); lineTo(528f, 229f); close() }
        c.drawPath(snow, fill("#FFFFFF"))
        val snow2 = Path().apply { moveTo(626f, 218f); lineTo(648f, 182f); lineTo(668f, 218f); close() }
        c.drawPath(snow2, fill("#FFFFFF"))

        // Green land + underground + ocean
        c.drawRect(8f, 356f, 376f, 432f, fill("#0284C7")) // Ocean
        c.drawRect(376f, 356f, W - 8f, 392f, fill("#86EFAC")) // Land
        c.drawRect(8f, 432f, W - 8f, H - 36f, fill("#B45309")) // Deep soil
        c.drawRect(376f, 392f, W - 8f, 432f, fill("#D97706")) // Sub-soil
        c.drawRect(376f, 432f, W - 8f, 456f, fill("#38BDF8")) // Groundwater aquifer band

        // River surface runoff
        val river = Path().apply { moveTo(508f, 294f); quadTo(446f, 344f, 370f, 364f) }
        c.drawPath(river, stroke("#0284C7", 10f))

        // Trees (transpiration)
        for (tx in listOf(422f, 452f)) {
            c.drawRect(tx - 4f, 336f, tx + 4f, 358f, fill("#78350F"))
            c.drawCircle(tx, 326f, 14f, fill("#16A34A"))
        }

        // Clouds
        fun cloud(x: Float, y: Float, dark: Boolean) {
            val cf = fill(if (dark) "#CBD5E1" else "#FFFFFF")
            val cs = stroke("#64748B", 1.8f)
            c.drawCircle(x - 28f, y, 22f, cf); c.drawCircle(x + 28f, y, 22f, cf)
            c.drawCircle(x, y - 10f, 28f, cf); c.drawRect(x - 28f, y - 4f, x + 28f, y + 22f, cf)
            c.drawLine(x - 28f, y + 22f, x + 28f, y + 22f, cs)
        }
        cloud(300f, 126f, dark = false)
        cloud(546f, 124f, dark = true)

        // Evaporation arrows (up from ocean)
        for (ex in listOf(140f, 194f, 248f)) {
            arrow(c, ex, 348f, ex, 214f, "#0284C7", 2.6f, 9f)
        }
        c.drawText("EVAPORATION", 194f, 292f, textPaint(11.5f, bold = true, color = Color.parseColor("#0C4A6E"), align = Paint.Align.CENTER))

        // Transpiration arrows (up from trees)
        arrow(c, 434f, 306f, 412f, 214f, "#15803D", 2.4f, 8f)
        c.drawText("Transpiration", 386f, 258f, textPaint(10.5f, bold = true, color = Color.parseColor("#14532D"), align = Paint.Align.CENTER))

        // Wind / Condensation arrow between clouds
        arrow(c, 356f, 124f, 488f, 124f, "#334155", 2.4f, 9f)
        c.drawText("CONDENSATION", 300f, 128f, textPaint(10.2f, bold = true, color = INK, align = Paint.Align.CENTER))

        // Rain drops (Precipitation)
        val rainP = stroke("#1D4ED8", 2.2f)
        for (rx in listOf(514f, 534f, 554f, 574f)) {
            c.drawLine(rx, 154f, rx - 4f, 174f, rainP)
            c.drawLine(rx - 6f, 186f, rx - 10f, 206f, rainP)
        }
        c.drawText("PRECIPITATION", 546f, 94f, textPaint(10.5f, bold = true, color = Color.parseColor("#1E3A8A"), align = Paint.Align.CENTER))
        c.drawText("(Rain / Snow)", 546f, 107f, textPaint(9.2f, color = SLATE, align = Paint.Align.CENTER))

        // Labels for Ocean, Surface Runoff, Groundwater
        c.drawText("COLLECTION (Ocean / Lake)", 192f, 400f, textPaint(12f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
        c.drawText("Surface Runoff", 494f, 336f, textPaint(10.5f, bold = true, color = Color.parseColor("#0F172A"), align = Paint.Align.CENTER))
        arrow(c, 560f, 396f, 560f, 434f, "#0C4A6E", 2.2f, 7f)
        c.drawText("Groundwater (Infiltration)", 546f, 449f, textPaint(10.5f, bold = true, color = Color.parseColor("#0C4A6E"), align = Paint.Align.CENTER))
    }

    // ────────────────────────── 10. FLOWER PARTS ──────────────────────────
    private fun drawFlowerParts(c: Canvas) {
        val cx = 360f; val baseY = 368f
        // Stem (Pedicel)
        c.drawRect(cx - 8f, baseY + 12f, cx + 8f, 468f, fill("#16A34A"))
        c.drawRect(cx - 8f, baseY + 12f, cx + 8f, 468f, stroke("#14532D", 1.8f))

        // Colorful Petals (Corolla)
        fun petal(angleDeg: Float) {
            c.save(); c.translate(cx, baseY - 22f); c.rotate(angleDeg)
            val p = Path().apply {
                moveTo(0f, 0f)
                cubicTo(-58f, -68f, -54f, -186f, 0f, -214f)
                cubicTo(54f, -186f, 58f, -68f, 0f, 0f)
                close()
            }
            c.drawPath(p, fill("#FBCFE8"))
            c.drawPath(p, stroke("#BE185D", 2.1f))
            c.restore()
        }
        petal(-48f); petal(48f); petal(-22f); petal(22f)

        // Green Sepals (Calyx)
        for (dir in listOf(-1f, 1f)) {
            val sp = Path().apply {
                moveTo(cx + dir * 20f, baseY + 2f)
                quadTo(cx + dir * 92f, baseY - 12f, cx + dir * 116f, baseY + 26f)
                quadTo(cx + dir * 68f, baseY + 28f, cx + dir * 14f, baseY + 18f)
                close()
            }
            c.drawPath(sp, fill("#4ADE80"))
            c.drawPath(sp, stroke("#14532D", 2f))
        }

        // Receptacle (Thalamus)
        c.drawOval(RectF(cx - 38f, baseY - 12f, cx + 38f, baseY + 26f), fill("#22C55E"))
        c.drawOval(RectF(cx - 38f, baseY - 12f, cx + 38f, baseY + 26f), stroke("#14532D", 2f))

        // Stamens (left & right — Filament + Anther)
        for (dir in listOf(-1f, 1f)) {
            for (spread in listOf(46f, 78f)) {
                val ax = cx + dir * spread
                val ay = if (spread > 60f) 208f else 178f
                val fp = Path().apply {
                    moveTo(cx + dir * 18f, baseY - 10f)
                    quadTo(cx + dir * (spread * 0.72f), 282f, ax, ay)
                }
                c.drawPath(fp, stroke("#CA8A04", 3.2f))
                c.drawOval(RectF(ax - 11f, ay - 7f, ax + 11f, ay + 7f), fill("#FACC15"))
                c.drawOval(RectF(ax - 11f, ay - 7f, ax + 11f, ay + 7f), stroke("#854D0E", 1.8f))
            }
        }

        // Central Pistil / Carpel (Ovary + Style + Stigma)
        c.drawRect(cx - 9f, 152f, cx + 9f, baseY - 58f, fill("#BBF7D0"))
        c.drawLine(cx - 9f, 152f, cx - 9f, baseY - 58f, stroke("#166534", 2f))
        c.drawLine(cx + 9f, 152f, cx + 9f, baseY - 58f, stroke("#166534", 2f))
        // Stigma
        c.drawOval(RectF(cx - 24f, 134f, cx + 24f, 158f), fill("#86EFAC"))
        c.drawOval(RectF(cx - 24f, 134f, cx + 24f, 158f), stroke("#166534", 2f))
        // Ovary
        c.drawOval(RectF(cx - 34f, baseY - 78f, cx + 34f, baseY + 2f), fill("#DCFCE7"))
        c.drawOval(RectF(cx - 34f, baseY - 78f, cx + 34f, baseY + 2f), stroke("#166534", 2.2f))
        // Ovules inside ovary
        for ((ox, oy) in listOf(-12f to -50f, 12f to -50f, -12f to -28f, 12f to -28f)) {
            c.drawCircle(cx + ox, baseY + oy, 7f, fill("#FDE047"))
            c.drawCircle(cx + ox, baseY + oy, 7f, stroke("#854D0E", 1.3f))
        }

        // Left Labels (Stamen + Petal + Sepal)
        leader(c, cx - 104f, 200f, 174f, 140f, "Petal (Corolla)", alignRight = true)
        leader(c, cx - 46f, 178f, 174f, 204f, "Anther", alignRight = true, subLabel = "(Pollen grains)")
        leader(c, cx - 64f, 258f, 174f, 268f, "Filament", alignRight = true, subLabel = "(Stamen stalk)")
        leader(c, cx - 92f, baseY + 14f, 174f, 358f, "Sepal (Calyx)", alignRight = true)
        leader(c, cx - 6f, 434f, 174f, 424f, "Pedicel (Stalk)", alignRight = true)

        // Right Labels (Pistil / Carpel)
        leader(c, cx + 20f, 146f, 548f, 140f, "Stigma", alignRight = false, subLabel = "(Sticky top)")
        leader(c, cx + 9f, 224f, 548f, 204f, "Style", alignRight = false)
        leader(c, cx + 30f, baseY - 40f, 548f, 274f, "Ovary", alignRight = false)
        leader(c, cx + 12f, baseY - 28f, 548f, 336f, "Ovules", alignRight = false, subLabel = "(Form seeds)")
        leader(c, cx + 30f, baseY + 12f, 548f, 404f, "Receptacle", alignRight = false, subLabel = "(Thalamus)")
    }

    // ────────────────────────── 11. ELECTRIC CIRCUIT ──────────────────────────
    private fun drawElectricCircuit(c: Canvas) {
        val wire = stroke("#0F172A", 3.2f)
        val left = 152f; val right = 568f; val top = 192f; val bottom = 372f

        // Top wire (broken for resistor 290..430)
        c.drawLine(left, top, 290f, top, wire)
        c.drawLine(430f, top, right, top, wire)
        // Left & right vertical wires
        c.drawLine(left, top, left, bottom, wire)
        c.drawLine(right, top, right, bottom, wire)
        // Bottom wire (broken for battery 224..286, switch 348..396, ammeter 466..522)
        c.drawLine(left, bottom, 224f, bottom, wire)
        c.drawLine(286f, bottom, 348f, bottom, wire)
        c.drawLine(396f, bottom, 466f, bottom, wire)
        c.drawLine(522f, bottom, right, bottom, wire)

        // Resistor zigzag (290..430 on top wire)
        val rez = Path().apply {
            moveTo(290f, top)
            lineTo(302f, top - 16f); lineTo(324f, top + 16f); lineTo(346f, top - 16f)
            lineTo(368f, top + 16f); lineTo(390f, top - 16f); lineTo(412f, top + 16f)
            lineTo(430f, top)
        }
        c.drawPath(rez, stroke("#B45309", 3.4f))
        c.drawText("R", 360f, top + 34f, textPaint(13f, bold = true, color = Color.parseColor("#92400E"), align = Paint.Align.CENTER))

        // Voltmeter in PARALLEL across Resistor (top loop at y = 112)
        val vTop = 114f
        c.drawLine(274f, top, 274f, vTop, wire)
        c.drawLine(446f, top, 446f, vTop, wire)
        c.drawLine(274f, vTop, 336f, vTop, wire)
        c.drawLine(384f, vTop, 446f, vTop, wire)
        c.drawCircle(274f, top, 4.5f, fill("#0F172A"))
        c.drawCircle(446f, top, 4.5f, fill("#0F172A"))
        c.drawCircle(360f, vTop, 24f, fill("#DBEAFE"))
        c.drawCircle(360f, vTop, 24f, stroke("#1D4ED8", 2.8f))
        c.drawText("V", 360f, vTop + 6f, textPaint(17f, bold = true, color = Color.parseColor("#1E3A8A"), align = Paint.Align.CENTER))
        c.drawText("+", 326f, vTop - 6f, textPaint(12f, bold = true, color = Color.parseColor("#DC2626")))
        c.drawText("−", 388f, vTop - 6f, textPaint(12f, bold = true, color = Color.parseColor("#1D4ED8")))

        // 2-cell Battery (224..286 on bottom)
        c.drawLine(224f, bottom - 24f, 224f, bottom + 24f, stroke("#DC2626", 3.2f)) // + long
        c.drawLine(242f, bottom - 12f, 242f, bottom + 12f, stroke("#1D4ED8", 5.2f)) // - short
        c.drawLine(242f, bottom, 266f, bottom, wire)
        c.drawLine(266f, bottom - 24f, 266f, bottom + 24f, stroke("#DC2626", 3.2f))
        c.drawLine(286f, bottom - 12f, 286f, bottom + 12f, stroke("#1D4ED8", 5.2f))
        c.drawText("+", 210f, bottom - 20f, textPaint(14f, bold = true, color = Color.parseColor("#DC2626")))
        c.drawText("−", 292f, bottom - 18f, textPaint(14f, bold = true, color = Color.parseColor("#1D4ED8")))

        // Closed plug key (Switch K) at 348..396
        c.drawArc(RectF(348f, bottom - 14f, 368f, bottom + 14f), 90f, 180f, false, wire)
        c.drawArc(RectF(376f, bottom - 14f, 396f, bottom + 14f), -90f, 180f, false, wire)
        c.drawCircle(372f, bottom, 4.5f, fill("#0F172A"))
        c.drawText("(•)", 372f, bottom - 20f, textPaint(11f, bold = true, color = MUTED, align = Paint.Align.CENTER))

        // Ammeter in SERIES at 466..522
        c.drawCircle(494f, bottom, 24f, fill("#DCFCE7"))
        c.drawCircle(494f, bottom, 24f, stroke("#15803D", 2.8f))
        c.drawText("A", 494f, bottom + 6f, textPaint(17f, bold = true, color = Color.parseColor("#14532D"), align = Paint.Align.CENTER))

        // Conventional current arrows (clockwise from + left terminal up -> right -> down)
        arrow(c, left, 310f, left, 250f, "#DC2626", 3f, 9f)
        arrow(c, 198f, top, 244f, top, "#DC2626", 3f, 9f)
        arrow(c, 480f, top, 526f, top, "#DC2626", 3f, 9f)
        arrow(c, right, 250f, right, 310f, "#DC2626", 3f, 9f)
        c.drawText("I", left - 18f, 286f, textPaint(14f, bold = true, color = Color.parseColor("#DC2626")))
        c.drawText("I", right + 12f, 286f, textPaint(14f, bold = true, color = Color.parseColor("#DC2626")))

        // Clean Labels
        leader(c, 384f, vTop, 540f, 108f, "Voltmeter (V)", alignRight = false, subLabel = "Connected in parallel")
        leader(c, 418f, top - 12f, 540f, 160f, "Resistor (R)", alignRight = false)
        leader(c, 152f, 276f, 114f, 276f, "Current (I)", alignRight = true, subLabel = "(+) to (−)")
        leader(c, 255f, bottom + 22f, 224f, 434f, "Battery (Cells)", alignRight = true)
        leader(c, 372f, bottom + 14f, 388f, 434f, "Closed Switch (K)", alignRight = false)
        leader(c, 494f, bottom + 24f, 548f, 434f, "Ammeter (A)", alignRight = false, subLabel = "Connected in series")
    }

    // ────────────────────────── 12. RESPIRATORY SYSTEM ──────────────────────────
    private fun drawRespiratorySystem(c: Canvas) {
        val cx = 336f
        // Nasal cavity & pharynx & larynx
        c.drawRoundRect(RectF(cx - 28f, 96f, cx + 12f, 126f), 12f, 12f, fill("#FED7AA"))
        c.drawRoundRect(RectF(cx - 28f, 96f, cx + 12f, 126f), 12f, 12f, stroke("#9A3412", 1.8f))
        c.drawRect(cx - 10f, 124f, cx + 10f, 154f, fill("#FECACA"))
        c.drawRoundRect(RectF(cx - 14f, 152f, cx + 14f, 174f), 6f, 6f, fill("#FCA5A5"))
        c.drawRoundRect(RectF(cx - 14f, 152f, cx + 14f, 174f), 6f, 6f, stroke("#991B1B", 1.6f))

        // Trachea with C-shaped cartilage rings
        c.drawRect(cx - 11f, 174f, cx + 11f, 256f, fill("#DBEAFE"))
        c.drawLine(cx - 11f, 174f, cx - 11f, 256f, stroke("#1D4ED8", 2f))
        c.drawLine(cx + 11f, 174f, cx + 11f, 256f, stroke("#1D4ED8", 2f))
        for (ry in 184..248 step 10) {
            c.drawLine(cx - 10f, ry.toFloat(), cx + 10f, ry.toFloat(), stroke("#1E40AF", 2.2f))
        }

        // Left & Right Lungs
        val rLung = Path().apply {
            moveTo(cx - 16f, 224f)
            cubicTo(cx - 98f, 218f, cx - 128f, 336f, cx - 104f, 404f)
            cubicTo(cx - 64f, 412f, cx - 22f, 400f, cx - 16f, 366f)
            close()
        }
        val lLung = Path().apply {
            moveTo(cx + 16f, 224f)
            cubicTo(cx + 98f, 218f, cx + 128f, 336f, cx + 104f, 404f)
            cubicTo(cx + 64f, 412f, cx + 22f, 400f, cx + 16f, 366f)
            close()
        }
        c.drawPath(rLung, fill("#FECDD3")); c.drawPath(rLung, stroke("#BE123C", 2.2f))
        c.drawPath(lLung, fill("#FECDD3")); c.drawPath(lLung, stroke("#BE123C", 2.2f))

        // Bronchi & Bronchioles
        val br = stroke("#1D4ED8", 4.5f)
        val br2 = stroke("#2563EB", 2.2f)
        c.drawLine(cx, 254f, cx - 54f, 290f, br)
        c.drawLine(cx, 254f, cx + 54f, 290f, br)
        for ((bx, by) in listOf(-86f to 276f, -92f to 326f, -64f to 362f, -44f to 342f)) {
            c.drawLine(cx - 54f, 290f, cx + bx, by, br2)
            c.drawCircle(cx + bx, by, 4f, fill("#FDA4AF"))
        }
        for ((bx, by) in listOf(86f to 276f, 92f to 326f, 64f to 362f, 44f to 342f)) {
            c.drawLine(cx + 54f, 290f, cx + bx, by, br2)
            c.drawCircle(cx + bx, by, 4f, fill("#FDA4AF"))
        }

        // Dome-shaped Diaphragm
        val dia = Path().apply {
            moveTo(cx - 116f, 424f)
            quadTo(cx, 378f, cx + 116f, 424f)
            lineTo(cx + 116f, 438f)
            quadTo(cx, 396f, cx - 116f, 438f)
            close()
        }
        c.drawPath(dia, fill("#FCA5A5")); c.drawPath(dia, stroke("#991B1B", 2f))

        // Alveoli magnified inset circle (bottom right)
        val ax = 594f; val ay = 342f
        c.drawCircle(ax, ay, 48f, fill("#FFF1F2"))
        c.drawCircle(ax, ay, 48f, stroke("#BE123C", 2f))
        c.drawLine(cx + 92f, 326f, ax - 46f, ay - 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B"); strokeWidth = 1.4f; style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        })
        c.drawLine(ax, ay - 36f, ax, ay - 10f, stroke("#2563EB", 4f))
        for ((dx, dy) in listOf(-16f to 0f, 16f to 0f, -10f to 16f, 10f to 16f, 0f to -2f, 0f to 20f)) {
            c.drawCircle(ax + dx, ay + dy, 11f, fill("#FDA4AF"))
            c.drawCircle(ax + dx, ay + dy, 11f, stroke("#9F1239", 1.5f))
        }
        c.drawText("Alveoli (Magnified)", ax, ay + 64f, textPaint(10.5f, bold = true, color = Color.parseColor("#881337"), align = Paint.Align.CENTER))
        c.drawText("O₂ / CO₂ exchange", ax, ay + 77f, textPaint(9.2f, color = MUTED, align = Paint.Align.CENTER))

        // Labels
        leader(c, cx - 24f, 110f, 180f, 110f, "Nasal Cavity", alignRight = true)
        leader(c, cx - 10f, 140f, 180f, 154f, "Pharynx", alignRight = true)
        leader(c, cx - 14f, 164f, 180f, 198f, "Larynx (Voice Box)", alignRight = true)
        leader(c, cx - 11f, 212f, 180f, 246f, "Trachea", alignRight = true, subLabel = "(Cartilage rings)")
        leader(c, cx - 42f, 282f, 180f, 304f, "Bronchus", alignRight = true)
        leader(c, cx - 84f, 326f, 180f, 356f, "Right Lung", alignRight = true)
        leader(c, cx - 70f, 414f, 180f, 422f, "Diaphragm", alignRight = true)

        leader(c, cx + 62f, 260f, 516f, 186f, "Left Lung", alignRight = false)
        leader(c, cx + 72f, 304f, 516f, 244f, "Bronchioles", alignRight = false)
    }

    // ────────────────────────── 13. DIGESTIVE SYSTEM ──────────────────────────
    private fun drawDigestiveSystem(c: Canvas) {
        val cx = 360f
        // Mouth
        c.drawRoundRect(RectF(cx - 42f, 84f, cx + 10f, 108f), 10f, 10f, fill("#FECACA"))
        c.drawRoundRect(RectF(cx - 42f, 84f, cx + 10f, 108f), 10f, 10f, stroke("#991B1B", 1.8f))
        // Salivary gland
        c.drawCircle(cx - 32f, 118f, 8f, fill("#FDE68A"))
        // Oesophagus
        c.drawRect(cx - 8f, 106f, cx + 8f, 212f, fill("#FDBA74"))
        c.drawLine(cx - 8f, 106f, cx - 8f, 212f, stroke("#9A3412", 1.8f))
        c.drawLine(cx + 8f, 106f, cx + 8f, 212f, stroke("#9A3412", 1.8f))

        // Liver (triangular lobe on left of diagram = anatomical right)
        val liver = Path().apply {
            moveTo(cx - 88f, 206f); lineTo(cx + 12f, 202f); lineTo(cx - 10f, 250f); lineTo(cx - 82f, 258f); close()
        }
        c.drawPath(liver, fill("#991B1B")); c.drawPath(liver, stroke("#450A0A", 2f))
        // Gall bladder (green pear under liver)
        c.drawOval(RectF(cx - 48f, 248f, cx - 26f, 268f), fill("#22C55E"))
        c.drawOval(RectF(cx - 48f, 248f, cx - 26f, 268f), stroke("#14532D", 1.5f))

        // J-shaped Stomach (right of diagram = anatomical left)
        val stom = Path().apply {
            moveTo(cx + 4f, 208f)
            cubicTo(cx + 82f, 200f, cx + 96f, 286f, cx + 22f, 294f)
            cubicTo(cx - 12f, 294f, cx - 10f, 262f, cx + 16f, 252f)
            close()
        }
        c.drawPath(stom, fill("#FCA5A5")); c.drawPath(stom, stroke("#991B1B", 2.2f))

        // Pancreas (yellow leaf below stomach)
        c.drawRoundRect(RectF(cx - 10f, 288f, cx + 68f, 308f), 10f, 10f, fill("#FDE047"))
        c.drawRoundRect(RectF(cx - 10f, 288f, cx + 68f, 308f), 10f, 10f, stroke("#854D0E", 1.6f))

        // Large Intestine (outer inverted-U frame)
        val colon = Path().apply {
            moveTo(cx - 72f, 412f); lineTo(cx - 72f, 326f); lineTo(cx + 72f, 326f); lineTo(cx + 72f, 412f); lineTo(cx + 8f, 418f); lineTo(cx, 456f)
        }
        c.drawPath(colon, stroke("#B45309", 24f))
        c.drawPath(colon, stroke("#FED7AA", 19f))

        // Coiled Small Intestine (inside large intestine)
        val si = Path().apply {
            moveTo(cx - 46f, 344f)
            for (row in 0 until 3) {
                val y = 348f + row * 22f
                lineTo(cx + 46f, y)
                arcTo(RectF(cx + 36f, y, cx + 56f, y + 11f), -90f, 180f)
                lineTo(cx - 46f, y + 11f)
                if (row < 2) arcTo(RectF(cx - 56f, y + 11f, cx - 36f, y + 22f), 90f, 180f)
            }
        }
        c.drawPath(si, stroke("#DB2777", 11f))
        c.drawPath(si, stroke("#FBCFE8", 7.5f))

        // Left Labels
        leader(c, cx - 38f, 96f, 198f, 98f, "Mouth (Buccal Cavity)", alignRight = true)
        leader(c, cx - 32f, 120f, 198f, 146f, "Salivary Gland", alignRight = true)
        leader(c, cx - 72f, 224f, 198f, 214f, "Liver", alignRight = true, subLabel = "(Secretes bile)")
        leader(c, cx - 44f, 258f, 198f, 274f, "Gall Bladder", alignRight = true)
        leader(c, cx - 76f, 366f, 198f, 358f, "Large Intestine", alignRight = true)
        leader(c, cx - 4f, 444f, 198f, 434f, "Rectum & Anus", alignRight = true)

        // Right Labels
        leader(c, cx + 8f, 160f, 526f, 160f, "Oesophagus", alignRight = false, subLabel = "(Food pipe)")
        leader(c, cx + 64f, 248f, 526f, 242f, "Stomach", alignRight = false)
        leader(c, cx + 64f, 298f, 526f, 304f, "Pancreas", alignRight = false)
        leader(c, cx + 42f, 376f, 526f, 382f, "Small Intestine", alignRight = false, subLabel = "(Digestion & absorption)")
    }

    // ────────────────────────── 14. DNA DOUBLE HELIX ──────────────────────────
    private fun drawDnaHelix(c: Canvas) {
        val xStart = 120f; val xEnd = 600f; val cy = 264f; val amp = 66f
        val pA = Path(); val pB = Path()

        // Base-pair rungs first (12 pairs)
        val pairs = listOf(
            Triple("A", "T", "#EF4444" to "#3B82F6"),
            Triple("G", "C", "#10B981" to "#F59E0B")
        )
        for (k in 0 until 13) {
            val t = (k + 0.5f) / 13f
            val x = xStart + (xEnd - xStart) * t
            val phase = t * 2.4 * PI
            val y1 = cy + (amp * sin(phase)).toFloat()
            val y2 = cy - (amp * sin(phase)).toFloat()
            if (kotlin.math.abs(y1 - y2) < 16f) continue
            val (b1, b2, cols) = pairs[k % 2]
            c.drawLine(x, y1, x, cy, stroke(cols.first, 6.5f))
            c.drawLine(x, cy, x, y2, stroke(cols.second, 6.5f))
            // Hydrogen bond tiny gap dot at midpoint
            c.drawCircle(x, cy, 3f, fill("#FFFFFF"))
            val topB = if (y1 < y2) b1 else b2
            val botB = if (y1 < y2) b2 else b1
            if (kotlin.math.abs(y1 - y2) > 58f) {
                c.drawText(topB, x, min(y1, y2) + 22f, textPaint(9.5f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
                c.drawText(botB, x, kotlin.math.max(y1, y2) - 14f, textPaint(9.5f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
            }
        }

        // Smooth helical sugar-phosphate backbones
        val steps = 160
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = xStart + (xEnd - xStart) * t
            val phase = t * 2.4 * PI
            val y1 = cy + (amp * sin(phase)).toFloat()
            val y2 = cy - (amp * sin(phase)).toFloat()
            if (i == 0) {
                pA.moveTo(x, y1); pB.moveTo(x, y2)
            } else {
                pA.lineTo(x, y1); pB.lineTo(x, y2)
            }
        }
        c.drawPath(pA, stroke("#4338CA", 11f))
        c.drawPath(pB, stroke("#0F766E", 11f))

        // 5' and 3' polarity labels
        c.drawText("5'", xStart - 22f, cy + 5f, textPaint(13f, bold = true, color = Color.parseColor("#4338CA")))
        c.drawText("3'", xEnd + 10f, cy + 62f, textPaint(13f, bold = true, color = Color.parseColor("#4338CA")))
        c.drawText("3'", xStart - 22f, cy - 16f, textPaint(13f, bold = true, color = Color.parseColor("#0F766E")))
        c.drawText("5'", xEnd + 10f, cy - 52f, textPaint(13f, bold = true, color = Color.parseColor("#0F766E")))

        // Color key strip above footer
        val keys = listOf(
            "A = Adenine" to "#EF4444", "T = Thymine" to "#3B82F6",
            "G = Guanine" to "#10B981", "C = Cytosine" to "#F59E0B"
        )
        keys.forEachIndexed { idx, (lbl, hex) ->
            val kx = 112f + idx * 140f
            c.drawRoundRect(RectF(kx, 422f, kx + 16f, 438f), 4f, 4f, fill(hex))
            c.drawText(lbl, kx + 22f, 434f, textPaint(11f, bold = true, color = INK))
        }

        // Pointer labels
        leader(c, 222f, cy - 66f, 204f, 128f, "Sugar-Phosphate", alignRight = true, subLabel = "Backbone")
        leader(c, 344f, cy, 360f, 120f, "Hydrogen Bonds", alignRight = false, subLabel = "(Between bases)")
        leader(c, 426f, cy - 30f, 524f, 134f, "Nitrogenous Base Pair", alignRight = false, subLabel = "(A–T or G–C)")
        leader(c, 222f, cy + 66f, 226f, 382f, "Major Groove", alignRight = true)
        leader(c, 480f, cy + 44f, 514f, 382f, "Complementary Strand", alignRight = false)
    }

    // ────────────────────────── 15. LAYERS OF THE EARTH ──────────────────────────
    private fun drawEarthLayers(c: Canvas) {
        val cx = 310f; val cy = 278f
        // Full outer globe (ocean + continents hint)
        c.drawCircle(cx, cy, 168f, fill("#2563EB"))
        // Green continent patches on left half
        c.drawOval(RectF(cx - 140f, cy - 112f, cx - 44f, cy - 22f), fill("#22C55E"))
        c.drawOval(RectF(cx - 118f, cy + 12f, cx - 48f, cy + 106f), fill("#16A34A"))
        c.drawCircle(cx, cy, 168f, stroke("#1E3A8A", 2.4f))

        // Cutaway wedge (0° to -90° = top-right quadrant expanded slightly: -100° to +15°)
        fun wedge(r: Float, hex: String) {
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rect, -92f, 118f, true, fill(hex))
            c.drawArc(rect, -92f, 118f, true, stroke("#1E293B", 1.4f))
        }
        wedge(168f, "#78350F") // Crust (thin brown edge)
        wedge(156f, "#EA580C") // Mantle (orange-red)
        wedge(96f, "#F59E0B")  // Outer Core (molten yellow-orange)
        wedge(48f, "#FEF08A")  // Inner Core (bright solid yellow)

        // Inner core circle highlight
        c.drawText("Solid", cx + 18f, cy - 12f, textPaint(8.8f, bold = true, color = Color.parseColor("#78350F"), align = Paint.Align.CENTER))

        // Right-side clean NCERT labels
        leader(c, cx + 106f, cy - 126f, 526f, 128f, "Crust", alignRight = false, subLabel = "5–70 km · Solid rock")
        leader(c, cx + 122f, cy - 64f, 526f, 206f, "Mantle", alignRight = false, subLabel = "~2,900 km · Semi-solid")
        leader(c, cx + 72f, cy - 22f, 526f, 286f, "Outer Core", alignRight = false, subLabel = "~2,200 km · Liquid Fe/Ni")
        leader(c, cx + 28f, cy - 4f, 526f, 366f, "Inner Core", alignRight = false, subLabel = "~1,220 km · Solid Fe/Ni")

        // Left surface note
        leader(c, cx - 108f, cy - 66f, 118f, 198f, "Continents", alignRight = true, subLabel = "(Lithosphere)")
        leader(c, cx - 128f, cy + 44f, 118f, 336f, "Oceans", alignRight = true, subLabel = "(Hydrosphere)")
    }

    // ────────────────────────── 16. SOLAR SYSTEM ──────────────────────────
    private fun drawSolarSystem(c: Canvas) {
        // Subtle dark slate space panel inside the crisp white textbook frame so orbits pop cleanly
        val box = RectF(16f, 68f, W - 16f, H - 50f)
        c.drawRoundRect(box, 14f, 14f, fill("#0F172A"))
        c.save()
        c.clipPath(Path().apply { addRoundRect(box, 14f, 14f, Path.Direction.CW) })

        val cy = 268f
        // Glowing Sun on the left edge
        c.drawCircle(24f, cy, 108f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 251, 191, 36) })
        c.drawCircle(16f, cy, 88f, fill("#F59E0B"))
        c.drawCircle(16f, cy, 76f, fill("#FDE047"))
        c.drawText("SUN", 46f, cy + 5f, textPaint(13f, bold = true, color = Color.parseColor("#78350F"), align = Paint.Align.CENTER))

        data class Planet(val name: String, val x: Float, val r: Float, val hex: String, val above: Boolean, val ring: Boolean = false)
        val planets = listOf(
            Planet("Mercury", 142f, 6.5f, "#9CA3AF", above = true),
            Planet("Venus", 184f, 10.5f, "#FCD34D", above = false),
            Planet("Earth", 232f, 11.5f, "#3B82F6", above = true),
            Planet("Mars", 280f, 8.8f, "#EF4444", above = false),
            Planet("Jupiter", 392f, 32f, "#FDBA74", above = true),
            Planet("Saturn", 488f, 25f, "#FDE68A", above = false, ring = true),
            Planet("Uranus", 574f, 16f, "#67E8F9", above = true),
            Planet("Neptune", 648f, 15.5f, "#60A5FA", above = false)
        )

        // Orbit arcs centered on the Sun
        val orbitP = stroke("#334155", 1.1f)
        for (p in planets) {
            val rad = p.x - 16f
            c.drawArc(RectF(16f - rad, cy - rad, 16f + rad, cy + rad), -34f, 68f, false, orbitP)
        }

        // Asteroid Belt dots between Mars (280) and Jupiter (392)
        val astP = fill("#94A3B8")
        for (i in 0 until 26) {
            val ang = (-26 + i * 2.1) * PI / 180.0
            val rad = 310f + ((i * 17) % 18)
            val ax = 16f + (rad * cos(ang)).toFloat()
            val ay = cy + (rad * sin(ang)).toFloat()
            if (ay in 92f..446f) c.drawCircle(ax, ay, if (i % 3 == 0) 2.2f else 1.4f, astP)
        }
        c.drawText("Asteroid Belt", 326f, 118f, textPaint(9.5f, bold = true, color = Color.parseColor("#CBD5E1"), align = Paint.Align.CENTER))

        // Draw planets + crisp white straight pointer lines + exact real-font names
        val lineW = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8"); strokeWidth = 1.2f }
        for (p in planets) {
            if (p.ring) {
                c.save(); c.translate(p.x, cy); c.rotate(-18f)
                c.drawOval(RectF(-44f, -10f, 44f, 10f), stroke("#E5C07B", 5f))
                c.restore()
            }
            c.drawCircle(p.x, cy, p.r, fill(p.hex))
            if (p.name == "Earth") {
                c.drawCircle(p.x - 3f, cy - 2f, 4f, fill("#22C55E"))
                c.drawCircle(p.x + 4f, cy + 3f, 3f, fill("#22C55E"))
            } else if (p.name == "Jupiter") {
                c.drawLine(p.x - 28f, cy - 8f, p.x + 28f, cy - 8f, stroke("#C2410C", 4f))
                c.drawLine(p.x - 26f, cy + 8f, p.x + 26f, cy + 8f, stroke("#EA580C", 3.5f))
            }
            val ly = if (p.above) cy - p.r - 46f else cy + p.r + 54f
            val dotY = if (p.above) cy - p.r - 3f else cy + p.r + 3f
            c.drawLine(p.x, dotY, p.x, if (p.above) ly + 8f else ly - 14f, lineW)
            c.drawText(p.name, p.x, ly, textPaint(11.5f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
        }

        // Subtle stars
        val starP = fill("#E2E8F0")
        for ((sx, sy) in listOf(124f to 102f, 250f to 124f, 430f to 108f, 610f to 112f, 672f to 164f, 164f to 418f, 384f to 432f, 598f to 424f)) {
            c.drawCircle(sx, sy, 1.4f, starP)
        }
        c.restore()
    }
}
