package com.smartfocusai.app

import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/** Maximum pixel dimension (width AND height) for all generated study diagrams & graphs (≤720p). */
internal const val MAX_STUDY_IMAGE_DIM_PX = 720

internal enum class StudyVisualKind {
    /** Pure coordinate / mathematical equation graph — ONLY numbers, axes, grid & equation (no part labels). */
    MATH_GRAPH,
    /** Physics optics ray diagram (mirror, lens, prism, glass slab) with exact rays & leader-line labels. */
    OPTICS_RAY,
    /** Labeled educational 2D textbook diagram (Biology, Chemistry, Physics, Geography, etc.) with pointer lines. */
    LABELED_DIAGRAM,
    /** Chronological History / Civics / Science timeline. */
    TIMELINE,
    /** Ordered Computer Science / Science / Economics flowchart or process steps. */
    FLOWCHART,
    /** General clean educational concept illustration / map without forced part arrows. */
    CONCEPT_DIAGRAM
}

internal data class StudyDiagramPart(
    val name: String,
    val hint: String = ""
)

internal data class AnchoredDiagramLabel(
    val name: String,
    val xNorm: Float,
    val yNorm: Float
)

internal data class StudyImageDecision(
    val allowed: Boolean,
    val needsLlmCheck: Boolean,
    val kind: StudyVisualKind,
    val subject: String,
    val cleanTopic: String,
    val title: String,
    val rejectionReason: String = ""
)

internal data class StudyDiagramBlueprint(
    val allowed: Boolean,
    val kind: StudyVisualKind,
    val subject: String,
    val title: String,
    val needsLabels: Boolean,
    val parts: List<StudyDiagramPart>,
    val visualPrompt: String,
    val timelineEvents: List<TimelineEventSpec> = emptyList(),
    val flowchartNodes: List<FlowchartNodeSpec> = emptyList(),
    val curveGraphSpec: ConceptualGraphSpec? = null,
    val rejectionReason: String = ""
)

internal data class TimelineEventSpec(
    val year: String,
    val title: String,
    val detail: String = ""
)

internal data class FlowchartNodeSpec(
    val label: String,
    val type: String = "process", // "start", "process", "decision", "end"
    val yesNote: String = "",
    val noNote: String = ""
)

internal data class ConceptualCurveSpec(
    val label: String,
    val points: List<Pair<Double, Double>>,
    val dashed: Boolean = false
)

internal data class ConceptualGraphSpec(
    val title: String,
    val xLabel: String,
    val yLabel: String,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val showNumbers: Boolean = true,
    val curves: List<ConceptualCurveSpec> = emptyList(),
    val equationStrings: List<String> = emptyList(),
    val markers: List<Triple<Double, Double, String>> = emptyList()
)

/** Thrown when a user requests a non-educational image (strictly blocked before image API calls). */
internal class StudyImagePolicyBlockedException(message: String) : Exception(message)

/**
 * Enforces **strictly educational / academic-only** image generation (Biology, Physics, Chemistry,
 * Mathematics, History, Geography, Civics, Economics, Computer Science, Commerce, Languages, etc.),
 * classifies whether the request needs a **math graph** (numbers + equation only), **optics ray
 * diagram**, **labeled textbook diagram** (clean 2D + pointer lines), **timeline**, or **flowchart**,
 * and caps every generated image to **≤ 720p** (`MAX_STUDY_IMAGE_DIM_PX = 720`).
 */
internal object GuruStudyImagePolicy {

    /** Guarantees both width & height are strictly `<= maxDimPx` while preserving aspect ratio. */
    fun computeStudyTargetDimensions(
        srcW: Int,
        srcH: Int,
        maxDimPx: Int = MAX_STUDY_IMAGE_DIM_PX
    ): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0) return maxDimPx to (maxDimPx * 3 / 4)
        val cap = max(64, maxDimPx)
        val longest = max(srcW, srcH)
        if (longest <= cap) return srcW to srcH
        val scale = cap.toDouble() / longest.toDouble()
        val dstW = max(64, (srcW * scale).roundToInt())
        val dstH = max(64, (srcH * scale).roundToInt())
        return min(cap, dstW) to min(cap, dstH)
    }

    // Explicit non-educational / entertainment / lifestyle / aesthetic patterns
    private val nonStudyBlockRegex = Regex(
        """\b(wallpaper|wallpapers|dp\b|profile\s+pic|pfp|avatar|selfie|gaming\s+logo|youtube\s+logo|clan\s+logo|esports|pubg|bgmi|free\s*fire|gta|minecraft|fortnite|valorant|pokemon|naruto|goku|anime|manga|waifu|hentai|cartoon\s+girl|cute\s+(cat|dog|puppy|kitten|girl|boy|baby)|hot\s+(girl|boy|woman|man)|sexy|bikini|nude|nsfw|lingerie|kissing|romance|romantic|boyfriend|girlfriend|gf|bf|couple\s+(photo|image|pic|art)|wedding|bridal|fashion|model\s+photoshoot|celebrity|bollywood|hollywood|actor|actress|singer|rapper|salman|shahrukh|virat|cristiano|messi|superhero|iron\s*man|spider\s*man|batman|superman|avengers|joker|thar\s+car|lamborghini|ferrari|bugatti|porsche|bmw\s+car|sports\s+car|supercar|superbike|ninja\s+bike|luxury\s+(car|house|villa|watch)|cyberpunk|neon\s+city|fantasy\s+dragon|unicorn|vampire|zombie|horror\s+ghost|scary\s+monster|meme|funny\s+pic|birthday\s+card|good\s+morning\s+image|aesthetic\s+(sunset|beach|room|girl|boy)|coffee\s+shop\s+aesthetic|tattoos?|gun|rifle|gangster|mafia|cigarette|alcohol|beer|wine|whisky|party\s+nightclub|instagram\s+reel|thumbnail)\b""",
        RegexOption.IGNORE_CASE
    )

    private val nonStudyHindiRegex = Regex(
        """(वॉलपेपर|डीपी|सेल्फी|बॉयफ्रेंड|गर्लफ्रेंड|रोमांटिक|कपल|हीरोइन|अभिनेत्री|बॉलीवुड|कार्टून|एनीमे|गेमिंग\s*लोगो|सुपरकार|थार|लैंबॉर्गिनी|बर्थडे|गुड\s*मॉर्निंग|मीम|डरावना\s*भूत|शादी|दुल्हन|प्यारी\s*बिल्ली|कुत्ता)""",
        RegexOption.IGNORE_CASE
    )

    // Strong academic / study signal keywords by subject (English + Hinglish + Hindi Devanagari)
    private val subjectMatchers: List<Pair<String, Regex>> = listOf(
        "Biology" to Regex(
            """\b(stomat(a|al)|guard\s+cell|xylem|phloem|vascular\s+bundle|photosynthesis|transpiration|chloroplast|chlorophyll|mitochondri(a|on)|ribosome|golgi|endoplasmic|lysosome|vacuole|nucleus|nucleolus|chromosome|dna|rna|double\s+helix|gene|allele|punnett|mendel|mitosis|meiosis|cell\s+(division|cycle|membrane|wall|structure)|plant\s+cell|animal\s+cell|prokaryot|eukaryot|bacteri(a|um)|bacteriophage|virus|amoeba|paramecium|euglena|hydra|spirogyra|yeast|fungi|mushroom\s+anatomy|lichen|bryophyte|pteridophyte|gymnosperm|angiosperm|dicot|monocot|leaf\s+(cross|section|ts|structure|anatomy|venation)|root\s+(hair|section|system|anatomy)|stem\s+(section|ts|anatomy)|flower\s+(structure|parts|ls|anatomy|reproduction)|stamen|pistil|carpel|ovule|pollen|pollination|fertilization|germination|seed\s+structure|embryo|human\s+(heart|brain|eye|ear|lung|lungs|kidney|liver|stomach|skin|tooth|teeth|skeleton|skull|digestive|respiratory|circulatory|excretory|nervous|endocrine|reproductive|lymphatic|muscular)|heart\s+(diagram|structure|chamber|blood|anatomy)|aorta|ventricle|atrium|alveoli|bronchi|diaphragm|nephron|bowman|glomerulus|kidney|ureter|neuron|synapse|axon|dendrite|reflex\s+arc|spinal\s+cord|cerebrum|cerebellum|medulla|retina|cornea|iris|cochlea|eardrum|tympanic|pituitary|thyroid|pancreas|insulin|endocrine|sperm|ovum|placenta|menstrual|blood\s+cell|rbc|wbc|platelet|antibody|antigen|tissue|epithelium|parenchyma|collenchyma|sclerenchyma|meristem|food\s+(chain|web)|trophic|ecological\s+pyramid|biodiversity|nitrogen\s+fixation|symbiosis|biogas\s+plant|sewage\s+treatment|pcr|plasmid|biotechnology|krebs|glycolysis|calvin\s+cycle|atp|enzyme|biology|bio|botany|zoology|anatomy|physiology|histology|randhra|koshika|hriday|pachan|shwasan|utsarjan|tantrika|beej|pushp|paudhe|patti)\b|रंध्र|स्टोमेटा|कोशिका|हृदय|मानव\s*(हृदय|मस्तिष्क|आँख|नेत्र|कान|फेफड़े|वृक्क|किडनी|पाचन|श्वसन|उत्सर्जन|कंकाल|तंत्रिका)|प्रकाश\s*संश्लेषण|माइटोकॉन्ड्रिया|क्लोरोप्लास्ट|नेफ्रॉन|न्यूरॉन|परागण|पुष्प|पत्ती|अमीबा|डीएनए|जीव\s*विज्ञान""",
            RegexOption.IGNORE_CASE
        ),
        "Physics" to Regex(
            """\b(ray\s+diagram|concave|convex|plane\s+mirror|spherical\s+mirror|lens|biconvex|biconcave|principal\s+axis|focal\s+(length|point)|centre\s+of\s+curvature|refraction|reflection|total\s+internal\s+reflection|tir|snell|prism|dispersion|vibgyor|rainbow\s+formation|glass\s+slab|lateral\s+shift|microscope|telescope|myopia|hypermetropia|presbyopia|astigmatism|young.?s\s+double\s+slit|diffraction|interference|polarization|electric\s+(circuit|field|dipole|motor|generator|bell)|circuit\s+diagram|ohm.?s\s+law|resistor|series\s+and\s+parallel|capacitor|inductor|wheatstone|meter\s+bridge|potentiometer|kirchhoff|galvanometer|ammeter|voltmeter|battery\s+circuit|magnetic\s+(field|flux|lines)|bar\s+magnet|solenoid|electromagnet|fleming|faraday|lenz|transformer|ac\s+generator|dc\s+generator|dc\s+motor|cyclotron|pendulum|projectile|inclined\s+plane|pulley|free\s+body\s+diagram|fbd|friction|newton.?s\s+law|torque|lever|centre\s+of\s+mass|gravitation|kepler|orbit|bernoulli|venturimeter|hydraulic|archimedes|pascal|manometer|barometer|surface\s+tension|capillary|wave|transverse|longitudinal|standing\s+wave|doppler|sound\s+wave|echo|sonar|carnot|thermodynamic|heat\s+engine|calorimeter|conduction|convection|radiation|bohr|rutherford|photoelectric|x-?ray|semiconductor|p-?n\s+junction|diode|rectifier|zener|transistor|npn|pnp|led\s+symbol|photodiode|solar\s+cell|logic\s+gate|nuclear\s+(fission|fusion|reactor)|vernier|screw\s+gauge|spherometer|spring\s+balance|velocity[\s-]+time|distance[\s-]+time|acceleration[\s-]+time|displacement[\s-]+time|v-?i\s+graph|physics|optics|mechanics|electrostatics|magnetism|darpan|prakash|vidyut|paripath|chumbak)\b|रे\s*डायग्राम|किरण\s*आरेख|अवतल|उत्तल|दर्पण|लेंस|प्रिज्म|अपवर्तन|परावर्तन|विद्युत\s*(परिपथ|मोटर|जनित्र|क्षेत्र)|चुंबकीय\s*क्षेत्र|ट्रांसफार्मर|ओम\s*का\s*नियम|भौतिक\s*विज्ञान|लोलक|प्रक्षेप्य""",
            RegexOption.IGNORE_CASE
        ),
        "Chemistry" to Regex(
            """\b(atom(ic)?\s*(structure|model|orbital)?|proton|neutron|electron|valence|shell|subshell|s-?p-?d-?f|hybridization|sp3|sp2|vsepr|molecular\s+orbital|periodic\s+table|ionic\s+bond|covalent\s+bond|metallic\s+bond|hydrogen\s+bond|lewis\s+(dot|structure)|benzene|cyclohexane|alkane|alkene|alkyne|isomer|functional\s+group|alcohol|aldehyde|ketone|carboxylic|ester|amino\s+acid|glucose\s+structure|diamond\s+structure|graphite\s+structure|fullerene|buckyball|nacl\s+(lattice|crystal)|crystal\s+lattice|unit\s+cell|bcc|fcc|allotrope|titration|burette|pipette|conical\s+flask|distillation|fractional\s+distillation|filtration|evaporation|sublimation|chromatography|centrifugation|separating\s+funnel|crystallization|electrolysis|electrolytic\s+cell|electroplating|galvanic\s+cell|daniell\s+cell|voltaic|salt\s+bridge|fuel\s+cell|dry\s+cell|lead\s+storage|blast\s+furnace|haber\s+process|contact\s+process|ostwald|solvay|chlor-?alkali|refining|metallurgy|froth\s+floatation|ph\s+scale|acid[\s-]+base|neutralization|exothermic|endothermic|activation\s+energy|reaction\s+(profile|coordinate|mechanism)|sn1|sn2|catalyst|equilibrium|soap\s+micelle|micelle|polymer|states\s+of\s+matter|phase\s+diagram|boyle.?s\s+law|charles.?s\s+law|chemistry|chemical|parmanu|anu|rasayan|avart\s+sarni)\b|परमाणु|अणु|आवर्त\s*सारणी|रासायनिक\s*बंध|बेंजीन|आसवन|विद्युत\s*अपघटन|रसायन\s*विज्ञान|अनुमापन|पीएच\s*स्केल|मिसेल""",
            RegexOption.IGNORE_CASE
        ),
        "Mathematics" to Regex(
            """\b(graph|plot|equation|parabola|hyperbola|ellipse|circle\s+(theorem|equation|parts|chord|tangent|sector)|conic\s+section|linear\s+equation|quadratic|cubic|polynomial|exponential|logarithm|log\s*\(|ln\s*\(|sin\s*\(|cos\s*\(|tan\s*\(|cot\s*\(|sec\s*\(|csc\s*\(|sine\s+wave|cosine\s+wave|trigonometr|unit\s+circle|pythagoras|pythagorean|triangle|isosceles|equilateral|right\s+triangle|congruen|similar\s+triangle|quadrilateral|parallelogram|rhombus|trapezium|trapezoid|polygon|hexagon|pentagon|angle|transversal|parallel\s+lines|bisector|median|altitude|centroid|orthocentre|circumcircle|incircle|cartesian|coordinate\s+(plane|geometry|axes)|number\s+line|inequality|venn\s+diagram|set\s+theory|bar\s+(graph|chart)|histogram|frequency\s+polygon|ogive|pie\s+chart|box\s+plot|scatter\s+plot|normal\s+distribution|bell\s+curve|probability\s+tree|matrix|matrices|determinant|vector|dot\s+product|cross\s+product|argand|complex\s+plane|derivative|tangent\s+line|integral|area\s+under|limit|function\s+graph|domain\s+and\s+range|cone|cylinder|sphere|hemisphere|frustum|cube|cuboid|pyramid|prism\s+geometry|tetrahedron|mensuration|fraction|math|maths|mathematics|algebra|calculus|geometry|statistics|samikaran|tribhuj|vritt|graaf)\b|ग्राफ|समीकरण|परवलय|अतिपरवलय|दीर्घवृत्त|वृत्त|त्रिभुज|चतुर्भुज|शंकु|बेलन|गोला|गणित|त्रिकोणमिति|ज्यामिति|वेन\s*आरेख|संख्या\s*रेखा""",
            RegexOption.IGNORE_CASE
        ),
        "History" to Regex(
            """\b(history|timeline|chronology|harappa|mohenjo[\s-]?daro|indus\s+valley|vedic|mahajanapada|maurya|ashoka|gupta\s+empire|chola|vijayanagara|delhi\s+sultanate|mughal|maratha|shivaji|revolt\s+of\s+1857|sepoy\s+mutiny|battle\s+of\s+(plassey|buxar|panipat|haldighati|waterloo|kalinga)|freedom\s+struggle|independence\s+movement|quit\s+india|non[\s-]?cooperation|civil\s+disobedience|dandi\s+march|jallianwala|partition\s+of\s+(india|bengal)|indian\s+national\s+congress|gandhi|subhas\s+chandra|french\s+revolution|russian\s+revolution|industrial\s+revolution|american\s+revolution|world\s+war|ww1|ww2|cold\s+war|renaissance|reformation|feudalism|mesopotamia|egyptian\s+civilization|roman\s+empire|greek\s+civilization|silk\s+road|stone\s+age|paleolithic|neolithic|bronze\s+age|iron\s+age|buddhism|jainism|sanchi\s+stupa|ajanta|ellora|historical\s+(map|timeline|empire|route|trade)|itihas|kranti|samrajya)\b|इतिहास|टाइमलाइन|कालक्रम|सिंधु\s*घाटी|हड़प्पा|मौर्य|गुप्त|मुगल|मराठा|1857\s*की\s*क्रांति|स्वतंत्रता\s*संग्राम|विश्व\s*युद्ध|फ्रांसीसी\s*क्रांति|औद्योगिक\s*क्रांति|रेशम\s*मार्ग""",
            RegexOption.IGNORE_CASE
        ),
        "Geography" to Regex(
            """\b(geography|water\s+cycle|hydrological|rock\s+cycle|carbon\s+cycle|nitrogen\s+cycle|oxygen\s+cycle|phosphorus\s+cycle|layers\s+of\s+(the\s+)?(earth|atmosphere|soil)|crust|mantle|outer\s+core|inner\s+core|troposphere|stratosphere|mesosphere|thermosphere|exosphere|ozone\s+layer|soil\s+profile|horizon|plate\s+tectonics|continental\s+drift|subduction|volcano|magma|earthquake|epicentre|seismic|tsunami|fold\s+mountain|block\s+mountain|rift\s+valley|river\s+(course|delta|meander|basin|oxbow|waterfall|tributary)|glacier|karst|monsoon|land\s+and\s+sea\s+breeze|sea\s+breeze|trade\s+winds|coriolis|pressure\s+belts|cyclone|anticyclone|rain\s+shadow|orographic\s+rain|convectional\s+rain|greenhouse\s+effect|global\s+warming|acid\s+rain|rainwater\s+harvesting|watershed|solar\s+system|planets|eclipse|solar\s+eclipse|lunar\s+eclipse|phases\s+of\s+(the\s+)?moon|tides|spring\s+tide|neap\s+tide|seasons|solstice|equinox|earth\s+tilt|latitude|longitude|heat\s+zones|torrid|temperate|frigid|time\s+zone|contour\s+lines|topograph|india\s+map|world\s+map|continent|ocean\s+current|biome|ecosystem|forest\s+layers|bhugol|jal\s+chakra|jwalamukhi|bhukamp|saurmandal|grahan|manchitra)\b|भूगोल|जल\s*चक्र|चट्टान\s*चक्र|कार्बन\s*चक्र|नाइट्रोजन\s*चक्र|पृथ्वी\s*की\s*परतें|वायुमंडल|ज्वालामुखी|भूकंप|सौरमंडल|सूर्य\s*ग्रहण|चंद्र\s*ग्रहण|मानसून|मानचित्र|मृदा\s*परिच्छेदिका|ग्रीनहाउस""",
            RegexOption.IGNORE_CASE
        ),
        "Computer Science" to Regex(
            """\b(flowchart|flow\s+chart|algorithm|data\s+structure|binary\s+tree|bst|avl\s+tree|b-?tree|heap|linked\s+list|stack\s+and\s+queue|queue|hash\s+table|trie|bfs|dfs|dijkstra|sorting|merge\s+sort|quick\s+sort|binary\s+search|recursion|big[\s-]?o|time\s+complexity|osi\s+(model|layer)|tcp/?ip|network\s+topology|star\s+topology|bus\s+topology|ring\s+topology|mesh\s+topology|router|switch|dns|http|client[\s-]+server|cloud\s+architecture|cpu\s+architecture|von\s+neumann|alu|control\s+unit|memory\s+hierarchy|cache|ram\s+and\s+rom|pipeline|operating\s+system|process\s+state|deadlock|paging|scheduling|dbms|er\s+diagram|entity\s+relationship|normalization|sql\s+join|compiler|finite\s+automata|dfa|nfa|turing\s+machine|neural\s+network|perceptron|cnn|transformer\s+architecture|machine\s+learning|decision\s+tree|k-?means|uml|class\s+diagram|use\s+case|sequence\s+diagram|state\s+diagram|block\s+diagram|sd?lc|agile|k-?map|karnaugh|flip[\s-]?flop|multiplexer|decoder|adder|half\s+adder|full\s+adder|microprocessor|8085|8086|computer\s+science)\b|फ्लोचार्ट|एल्गोरिदम|सीपीयू|कंप्यूटर|नेटवर्क\s*टोपोलॉजी|डेटा\s*स्ट्रक्चर""",
            RegexOption.IGNORE_CASE
        ),
        "Economics" to Regex(
            """\b(demand\s+(and\s+)?supply|supply\s+curve|demand\s+curve|market\s+equilibrium|price\s+elasticity|indifference\s+curve|budget\s+line|production\s+possibility|ppc|ppf|circular\s+flow\s+of\s+income|business\s+cycle|lorenz\s+curve|phillips\s+curve|laffer\s+curve|kuznets|marginal\s+(cost|revenue|utility)|average\s+cost|law\s+of\s+diminishing|monopoly|oligopoly|perfect\s+competition|gdp|inflation|monetary\s+policy|fiscal\s+policy|balance\s+sheet|ledger|accounting\s+cycle|trial\s+balance|cash\s+flow|break[\s-]?even|swot|economics|commerce|accountancy|arthshastra|mang\s+aur\s+purti)\b|अर्थशास्त्र|मांग\s*(और|एवं)?\s*पूर्ति|मुद्रास्फीति|संतुलन\s*वक्र""",
            RegexOption.IGNORE_CASE
        ),
        "Civics & Polity" to Regex(
            """\b(constitution|preamble|fundamental\s+rights|directive\s+principles|parliament|lok\s+sabha|rajya\s+sabha|legislature|executive|judiciary|three\s+branches|separation\s+of\s+powers|federalism|supreme\s+court|high\s+court|court\s+hierarchy|panchayati\s+raj|three[\s-]?tier|municipality|election\s+commission|united\s+nations|un\s+organs|democracy|government\s+structure|bill\s+to\s+law|civics|polity|political\s+science|nagrik\s+shastra|samvidhan|sansad)\b|संविधान|संसद|लोकसभा|राज्यसभा|न्यायपालिका|कार्यपालिका|विधायिका|पंचायती\s*राज|मौलिक\s*अधिकार|नागरिक\s*शास्त्र""",
            RegexOption.IGNORE_CASE
        ),
        "General Studies" to Regex(
            """\b(ncert|cbse|icse|jee|neet|upsc|ssc|board\s+exam|class\s+[0-9]{1,2}|grade\s+[0-9]{1,2}|textbook|syllabus|chapter|study\s+diagram|educational\s+diagram|scientific\s+diagram|labeled\s+diagram|labelled\s+diagram|schematic|cross[\s-]?section|longitudinal\s+section|mind\s+map|concept\s+map|hierarchy\s+chart|maslow|bloom.?s\s+taxonomy|tense\s+chart|parts\s+of\s+speech|grammar\s+chart|sentence\s+tree|vyakaran|sandhi|samas|food\s+pyramid|balanced\s+diet|vitamins\s+chart|first\s+aid|crop\s+rotation|irrigation|drip\s+irrigation|engineering\s+drawing|orthographic|isometric|stress[\s-]+strain|bending\s+moment|shear\s+force|four[\s-]?stroke\s+engine|internal\s+combustion|steam\s+turbine|hydroelectric|wind\s+turbine|thermal\s+power|solar\s+panel\s+working|water\s+treatment|waste\s+management)\b|व्याकरण|संधि|समास|एनसीईआरटी|संतुलित\s*आहार|खाद्य\s*पिरामिड|माइंड\s*मैप""",
            RegexOption.IGNORE_CASE
        )
    )

    private val algebraicEquationHintRegex = Regex(
        """(?<![a-zA-Z])(y|f\s*\(\s*x\s*\)|g\s*\(\s*x\s*\)|x)\s*=|x\s*(\^|²|³)|y\s*(\^|²|³)|\d\s*x\s*[+\-]\s*\d*\s*y\s*=|\b(sin|cos|tan|log|ln|sqrt|exp)\s*\(\s*[^)]*x""",
        RegexOption.IGNORE_CASE
    )

    private val mathGraphWordRegex = Regex(
        """\b(graph|plot|curve|graaf|parabola|hyperbola|ellipse|sine\s+wave|cosine\s+wave|bar\s+graph|histogram|ogive|pie\s+chart|scatter\s+plot|number\s+line|cartesian|v-?i\s+graph|v-?t\s+graph|s-?t\s+graph|velocity[\s-]+time|distance[\s-]+time|demand\s+and\s+supply|supply\s+and\s+demand|indifference\s+curve|ppc\s+curve|stress[\s-]+strain|heating\s+curve|cooling\s+curve|phase\s+diagram|energy\s+profile|bell\s+curve|normal\s+distribution)\b|ग्राफ|वक्र|आलेख""",
        RegexOption.IGNORE_CASE
    )

    private val timelineWordRegex = Regex(
        """\b(timeline|time[\s-]?line|chronolog(y|ical)|events\s+of\s+1[0-9]{3}|important\s+dates)\b|टाइमलाइन|कालक्रम""",
        RegexOption.IGNORE_CASE
    )

    private val flowchartWordRegex = Regex(
        """\b(flowchart|flow\s+chart|process\s+chart|step[\s-]+by[\s-]+step\s+chart|algorithm\s+diagram)\b|फ्लोचार्ट""",
        RegexOption.IGNORE_CASE
    )

    private val mapOrCleanConceptRegex = Regex(
        """\b(map\s+of|india\s+map|world\s+map|historical\s+map|empire\s+map|trade\s+route|silk\s+road|monument|tense\s+chart|parts\s+of\s+speech|periodic\s+table)\b|मानचित्र""",
        RegexOption.IGNORE_CASE
    )

    /** Strips boilerplate request words ("generate an image of", "ki image banao", etc.) to get a clean topic. */
    fun extractCleanTopic(rawPrompt: String): String {
        var s = rawPrompt.trim()
            .replace(Regex("""^/(imagine|draw|paint|img|image|diagram|graph)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(
                Regex(
                    """^(please\s+|plz\s+|can\s+you\s+|could\s+you\s+|bhai\s+|sir\s+|mujhe\s+)?(generate|create|draw|paint|make|render|plot|sketch|design|give)\s+(me\s+)?(an?\s+)?(clean\s+|simple\s+|hd\s+|4k\s+|clear\s+|good\s+|achha\s+|labeled\s+|labelled\s+|2d\s+|ncert\s+|textbook\s+|scientific\s+|study\s+|ai\s+)*(image|photo|picture|pic|diagram|illustration|sketch|drawing|figure|art|artwork|poster|chart|graph)\s+(of|for|showing|on)?\s*""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex(
                    """\b(ka|ki|ke)\s+(clean\s+|simple\s+|clear\s+|ek\s+|labeled\s+|labelled\s+|ai\s+)?(image|photo|picture|pic|diagram|chitra|tasveer|tasvir|sketch|figure|aarekh|chart|graaf|graph)\s*(generate\s*(karo|kar\s*do|kro|kijiye)?|banao|bana\s*do|bna\s*do|banaye|bnaye|bana\s*kar\s*do|create\s*karo|draw\s*karo|plot\s*karo|dikhao)?\s*$""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex(
                    """\b(generate\s*(karo|kar\s*do|kro|kijiye)|banao|bana\s*do|bna\s*do|banaye|bnaye|create\s*karo|draw\s*karo|plot\s*karo)\s*$""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex("""(का|की|के)?\s*(इमेज|फोटो|फ़ोटो|तस्वीर|चित्र|आरेख|डायग्राम|ग्राफ)\s*(बनाओ|बना\s*दो|बनाइए|बनाएं|जनरेट\s*करो|बना\s*कर\s*दो)?\s*$"""),
                ""
            )
            .replace(Regex("""^(ek|a|an|the|is|yeh|ye|maths?\s+ke\s+is\s+equation\s+ka)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.', ',', ':', '-', '?', '!')
        if (s.length < 2) s = rawPrompt.trim()
        return s.take(220)
    }

    private fun toTitleCase(input: String): String {
        val trimmed = input.trim().take(64)
        if (trimmed.isEmpty()) return "Study Diagram"
        if (trimmed.contains("=")) return trimmed
        val minor = setOf("of", "in", "on", "at", "to", "for", "and", "or", "the", "a", "an", "with", "by", "from", "vs")
        return trimmed.split(Regex("""\s+"""))
            .mapIndexed { idx, w ->
                val lower = w.lowercase(Locale.US)
                when {
                    w.length <= 4 && w.all { it.isUpperCase() || it.isDigit() } -> w
                    idx > 0 && lower in minor -> lower
                    else -> lower.replaceFirstChar { it.titlecase(Locale.US) }
                }
            }
            .joinToString(" ")
    }

    /**
     * Evaluates whether [rawPrompt] is a valid academic/study topic and classifies its visual type.
     * - Returns `allowed = false, needsLlmCheck = false` for clear non-study prompts (instant block).
     * - Returns `allowed = true, needsLlmCheck = false` for clear study prompts (instant allow).
     * - Returns `allowed = false, needsLlmCheck = true` for ambiguous prompts (let connected chat LLM verify).
     */
    fun evaluateStudyPrompt(rawPrompt: String): StudyImageDecision {
        val clean = rawPrompt.trim()
        val topic = extractCleanTopic(clean)
        if (clean.length < 2) {
            return StudyImageDecision(
                allowed = false,
                needsLlmCheck = false,
                kind = StudyVisualKind.LABELED_DIAGRAM,
                subject = "Study",
                cleanTopic = topic,
                title = "Study Diagram",
                rejectionReason = "Kripya koi study topic, diagram ya maths equation likhein."
            )
        }

        // Check explicit academic subject match first (prefer specific domain subject over generic "graph" in Mathematics)
        val matchedSubject = subjectMatchers
            .filter { it.first != "Mathematics" && it.first != "General Studies" }
            .firstOrNull { (_, rx) -> rx.containsMatchIn(clean) }?.first
            ?: subjectMatchers.firstOrNull { (_, rx) -> rx.containsMatchIn(clean) }?.first
        val hasEquation = algebraicEquationHintRegex.containsMatchIn(clean) ||
            MathExprParser.extractEquations(clean).isNotEmpty()
        val opticsSpec = OpticsRaySpecParser.parse(clean)

        // Check non-study blocklist (always block unless genuine academic context like "anime" isn't study)
        val hitsNonStudy = nonStudyBlockRegex.containsMatchIn(clean) || nonStudyHindiRegex.containsMatchIn(clean)
        if (hitsNonStudy && opticsSpec == null && !hasEquation && matchedSubject == null) {
            return StudyImageDecision(
                allowed = false,
                needsLlmCheck = false,
                kind = StudyVisualKind.CONCEPT_DIAGRAM,
                subject = "Non-Study",
                cleanTopic = topic,
                title = toTitleCase(topic),
                rejectionReason = "Yeh padhai-likhai (academic/study) ka topic nahi lag raha hai."
            )
        }
        // Even if prompt says "diagram of anime girl" or "wallpaper of solar system", block obvious wallpaper/nsfw/logo/entertainment
        if (hitsNonStudy && Regex("""\b(wallpaper|selfie|pfp|dp|gaming\s+logo|bikini|nude|nsfw|sexy|hentai|waifu|anime|boyfriend|girlfriend|romantic|couple|celebrity|bollywood|superhero|iron\s*man|spider\s*man|batman|lamborghini|ferrari|bugatti|thar|pubg|bgmi|free\s*fire|meme|tattoo|gangster)\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return StudyImageDecision(
                allowed = false,
                needsLlmCheck = false,
                kind = StudyVisualKind.CONCEPT_DIAGRAM,
                subject = "Non-Study",
                cleanTopic = topic,
                title = toTitleCase(topic),
                rejectionReason = "Wallpapers, entertainment, gaming logos, cars, celebrities ya personal/casual photos allowed nahi hain."
            )
        }

        // 1. Exact Physics Optics Ray Diagram (concave/convex mirror, lens, prism, glass slab)
        if (opticsSpec != null) {
            return StudyImageDecision(
                allowed = true,
                needsLlmCheck = false,
                kind = StudyVisualKind.OPTICS_RAY,
                subject = "Physics",
                cleanTopic = topic,
                title = opticsSpec.title
            )
        }

        // 2. Explicit Maths Equation Graph or Study Graph
        if (hasEquation || mathGraphWordRegex.containsMatchIn(clean)) {
            val subject = when {
                hasEquation -> "Mathematics"
                matchedSubject != null -> matchedSubject
                else -> "Mathematics"
            }
            val eqs = MathExprParser.extractEquations(clean)
            val title = if (eqs.isNotEmpty()) {
                eqs.joinToString("  &  ") { it.displayLabel }.take(62)
            } else {
                toTitleCase(topic)
            }
            return StudyImageDecision(
                allowed = true,
                needsLlmCheck = false,
                kind = StudyVisualKind.MATH_GRAPH,
                subject = subject,
                cleanTopic = topic,
                title = title
            )
        }

        // 3. History / Science Timeline
        if (timelineWordRegex.containsMatchIn(clean)) {
            return StudyImageDecision(
                allowed = true,
                needsLlmCheck = false,
                kind = StudyVisualKind.TIMELINE,
                subject = matchedSubject ?: "History",
                cleanTopic = topic,
                title = toTitleCase(topic)
            )
        }

        // 4. CS / Science / Process Flowchart
        if (flowchartWordRegex.containsMatchIn(clean)) {
            return StudyImageDecision(
                allowed = true,
                needsLlmCheck = false,
                kind = StudyVisualKind.FLOWCHART,
                subject = matchedSubject ?: "Computer Science",
                cleanTopic = topic,
                title = toTitleCase(topic)
            )
        }

        // 5. Clear academic subject match → Labeled Textbook Diagram (or Map/Concept)
        if (matchedSubject != null) {
            val kind = if (mapOrCleanConceptRegex.containsMatchIn(clean)) {
                StudyVisualKind.CONCEPT_DIAGRAM
            } else {
                StudyVisualKind.LABELED_DIAGRAM
            }
            return StudyImageDecision(
                allowed = true,
                needsLlmCheck = false,
                kind = kind,
                subject = matchedSubject,
                cleanTopic = topic,
                title = toTitleCase(topic)
            )
        }

        // 6. Ambiguous prompt — defer to connected LLM classifier if available; otherwise reject politely
        val asksLabeledDiagram = Regex("""\b(diagram|labelled|labeled|parts\s+of|structure\s+of|anatomy\s+of|working\s+of|cycle\s+of|cross[\s-]?section|aarekh)\b|आरेख|संरचना|भागों\s*के\s*नाम""", RegexOption.IGNORE_CASE)
            .containsMatchIn(clean)
        return StudyImageDecision(
            allowed = false,
            needsLlmCheck = true,
            kind = if (asksLabeledDiagram) StudyVisualKind.LABELED_DIAGRAM else StudyVisualKind.CONCEPT_DIAGRAM,
            subject = "General Studies",
            cleanTopic = topic,
            title = toTitleCase(topic),
            rejectionReason = "Yeh clear study/subject topic nahi laga. Kripya subject ya diagram ka naam saaf likhein (jaise: 'stomata diagram', 'concave mirror ray diagram', 'y = x^2 - 4x + 3 graph')."
        )
    }

    fun buildRejectionMessage(rawPrompt: String, customReason: String = ""): String {
        val reasonLine = customReason.trim().takeIf { it.isNotEmpty() }
            ?: "Yeh topic padhai-likhai (study/academic) category me nahi aata."
        return buildString {
            appendLine("**Only Study Diagrams & Graphs Allowed**")
            appendLine()
            appendLine(reasonLine)
            appendLine()
            appendLine("Smart Focus AI me image generation sirf **padhai-likhai (≤720p textbook diagrams & graphs)** ke liye set hai:")
            appendLine("- **Biology:** Stomata, Plant/Animal Cell, Human Heart, Nephron, Neuron, Flower, Leaf, DNA")
            appendLine("- **Physics:** Ray diagrams (concave/convex mirror & lens, prism, glass slab), Electric Circuits, Motor, Generator")
            appendLine("- **Chemistry:** Atomic Structure, Benzene, Electrolysis, Titration, Distillation, Reaction Energy Graph")
            appendLine("- **Maths:** Equation graphs (`y = x^2 - 4x + 3`, `y = sin(x)`, `2x + 3y = 6`, `x^2 + y^2 = 25`), Geometry, Venn diagrams")
            appendLine("- **History / Geography / Civics / Economics / CS:** Timelines, Water Cycle, Volcano, Earth Layers, Demand-Supply Curve, Flowcharts, OSI Model")
        }.trim()
    }

    // Curated NCERT textbook parts table for instant accurate fallback (zero gibberish, exact exam spelling)
    private data class KnownDiagramEntry(
        val pattern: Regex,
        val subject: String,
        val title: String,
        val sceneHint: String,
        val parts: List<StudyDiagramPart>
    )

    private val knownDiagrams: List<KnownDiagramEntry> = listOf(
        KnownDiagramEntry(
            pattern = Regex("""\b(stomat(a|al)|randhra)\b|रंध्र|स्टोमेटा""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of Stomata",
            sceneHint = "open stoma cross-section showing two green bean-shaped guard cells enclosing a central oval stomatal pore, small green oval chloroplasts, two dark nuclei, clear vacuoles, thick inner cell wall around the pore, surrounded by pale light-green epidermal cells",
            parts = listOf(
                StudyDiagramPart("Guard Cells", "Bean-shaped cells that control opening & closing of pore"),
                StudyDiagramPart("Stomatal Pore", "Central opening for CO2/O2 gas exchange & transpiration"),
                StudyDiagramPart("Chloroplast", "Performs photosynthesis inside guard cells"),
                StudyDiagramPart("Nucleus", "Controls cellular activities of guard cells"),
                StudyDiagramPart("Vacuole", "Stores water and regulates turgor pressure"),
                StudyDiagramPart("Epidermal Cell", "Protective cells surrounding the stomata")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(plant\s+cell|padap\s+koshika)\b|पादप\s*कोशिका""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of a Plant Cell",
            sceneHint = "hexagonal 2D plant cell cross-section with thick green outer cell wall, thin inner plasma membrane, one large central pale-blue vacuole, purple round nucleus on one side, green oval chloroplasts, orange bean-shaped mitochondria, light yellow cytoplasm",
            parts = listOf(
                StudyDiagramPart("Cell Wall", "Rigid cellulose outer layer providing shape & protection"),
                StudyDiagramPart("Cell Membrane", "Selectively permeable inner membrane"),
                StudyDiagramPart("Vacuole", "Large central sac maintaining turgidity"),
                StudyDiagramPart("Nucleus", "Contains DNA and controls cell activities"),
                StudyDiagramPart("Chloroplast", "Site of photosynthesis containing chlorophyll"),
                StudyDiagramPart("Mitochondria", "Powerhouse of the cell (ATP production)")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(animal\s+cell|jantu\s+koshika)\b|जंतु\s*कोशिका""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of an Animal Cell",
            sceneHint = "rounded oval 2D animal cell cross-section with soft outer plasma membrane, central purple nucleus, surrounding ER folds, orange bean-shaped mitochondria, stacked Golgi body, tiny lysosomes, pale peach cytoplasm",
            parts = listOf(
                StudyDiagramPart("Cell Membrane", "Outer flexible boundary controlling transport"),
                StudyDiagramPart("Nucleus", "Controls growth, metabolism & heredity"),
                StudyDiagramPart("Cytoplasm", "Jelly-like matrix holding cell organelles"),
                StudyDiagramPart("Mitochondria", "Generates cellular energy (ATP)"),
                StudyDiagramPart("Golgi Body", "Packages and transports proteins"),
                StudyDiagramPart("Ribosome", "Site of protein synthesis")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(human\s+heart|heart\s+(diagram|structure|anatomy)|hriday)\b|मानव\s*हृदय|हृदय""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of Human Heart",
            sceneHint = "simple clean NCERT 2D frontal cross-section of four-chambered human heart with blue right side (deoxygenated) and red/pink left side (oxygenated), clear muscular septum dividing chambers, large aorta arch at top, vena cava, pulmonary artery, pulmonary vein, clear valves",
            parts = listOf(
                StudyDiagramPart("Aorta", "Largest artery carrying oxygenated blood to body"),
                StudyDiagramPart("Vena Cava", "Brings deoxygenated blood from body to right atrium"),
                StudyDiagramPart("Left Atrium", "Receives oxygenated blood from lungs"),
                StudyDiagramPart("Right Atrium", "Receives deoxygenated blood from body"),
                StudyDiagramPart("Left Ventricle", "Pumps oxygenated blood through aorta"),
                StudyDiagramPart("Right Ventricle", "Pumps deoxygenated blood to lungs"),
                StudyDiagramPart("Septum", "Muscular wall separating oxygenated & deoxygenated blood")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(neuron|nerve\s+cell|tantrika\s+koshika)\b|न्यूरॉन|तंत्रिका\s*कोशिका""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of a Neuron",
            sceneHint = "horizontal 2D NCERT diagram of a multipolar neuron with branched dendrites on left, star-shaped cell body (cyton) with central nucleus, long axon covered by segmented yellow myelin sheath blocks, and branched axon terminals on right",
            parts = listOf(
                StudyDiagramPart("Dendrite", "Receives incoming nerve impulses"),
                StudyDiagramPart("Cell Body", "Contains nucleus & cytoplasm (cyton)"),
                StudyDiagramPart("Nucleus", "Control centre of the neuron"),
                StudyDiagramPart("Axon", "Long fibre conducting impulse away from cell body"),
                StudyDiagramPart("Myelin Sheath", "Insulating cover speeding up impulse conduction"),
                StudyDiagramPart("Nerve Ending", "Passes signal to next neuron across synapse")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(nephron)\b|नेफ्रॉन""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of a Nephron",
            sceneHint = "clean 2D NCERT diagram of a nephron with cup-shaped Bowman's capsule enclosing red capillary tuft (glomerulus), coiled tubular part (PCT), U-shaped Loop of Henle going downward, coiled DCT, connecting into vertical collecting duct on right",
            parts = listOf(
                StudyDiagramPart("Bowman's Capsule", "Cup-shaped structure collecting glomerular filtrate"),
                StudyDiagramPart("Glomerulus", "Capillary cluster for ultrafiltration of blood"),
                StudyDiagramPart("Tubule", "Selectively reabsorbs glucose, water & salts"),
                StudyDiagramPart("Loop of Henle", "Concentrates urine by water & ion balance"),
                StudyDiagramPart("Collecting Duct", "Collects final urine toward renal pelvis")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(mitochondri(a|on))\b|माइटोकॉन्ड्रिया""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of Mitochondrion",
            sceneHint = "clean 2D longitudinal cutaway of a bean-shaped mitochondrion showing smooth outer membrane, deeply folded inner membrane forming cristae ridges, pale yellow inner matrix, tiny ribosome dots, and circular DNA loop",
            parts = listOf(
                StudyDiagramPart("Outer Membrane", "Smooth protective external boundary"),
                StudyDiagramPart("Inner Membrane", "Folded membrane hosting ATP synthase"),
                StudyDiagramPart("Cristae", "Folds increasing surface area for respiration"),
                StudyDiagramPart("Matrix", "Fluid space where Krebs cycle occurs"),
                StudyDiagramPart("Ribosome", "Synthesizes mitochondrial proteins")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(chloroplast)\b|क्लोरोप्लास्ट""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of Chloroplast",
            sceneHint = "clean 2D oval cutaway of green chloroplast showing double outer & inner membrane, stacks of coin-like thylakoids (grana) connected by stroma lamellae bridges, inside pale green stroma fluid",
            parts = listOf(
                StudyDiagramPart("Outer Membrane", "Smooth permeable outer envelope"),
                StudyDiagramPart("Inner Membrane", "Regulates transport into stroma"),
                StudyDiagramPart("Granum", "Stack of thylakoids for light reaction"),
                StudyDiagramPart("Thylakoid", "Disc containing chlorophyll pigment"),
                StudyDiagramPart("Stroma", "Fluid site of dark reaction (Calvin cycle)")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(flower|pushp)\b|पुष्प""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Longitudinal Section of a Flower",
            sceneHint = "clean 2D NCERT longitudinal section of a bisexual hibiscus-like flower showing green sepals at base, pink petals, central flask-shaped pistil (stigma, style, swollen ovary with ovules), surrounding stamens (filament & yellow anther)",
            parts = listOf(
                StudyDiagramPart("Petal", "Brightly coloured part attracting pollinators"),
                StudyDiagramPart("Sepal", "Green outer leaf protecting the flower bud"),
                StudyDiagramPart("Anther", "Male part producing pollen grains"),
                StudyDiagramPart("Filament", "Stalk holding up the anther"),
                StudyDiagramPart("Stigma", "Sticky top tip receiving pollen"),
                StudyDiagramPart("Ovary", "Contains ovules; develops into fruit")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(human\s+eye|eye\s+(diagram|structure|anatomy))\b|मानव\s*(नेत्र|आँख)""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Structure of Human Eye",
            sceneHint = "clean 2D NCERT sagittal cross-section of spherical human eyeball facing left: clear curved cornea in front, coloured iris with central pupil opening, oval crystalline lens held by ciliary muscles, pale interior vitreous humour, inner retina layer at back, and optic nerve exiting right",
            parts = listOf(
                StudyDiagramPart("Cornea", "Transparent front bulge refracting incoming light"),
                StudyDiagramPart("Iris", "Controls pupil size and regulates light entry"),
                StudyDiagramPart("Pupil", "Opening through which light enters the eye"),
                StudyDiagramPart("Eye Lens", "Focuses sharp inverted image on retina"),
                StudyDiagramPart("Retina", "Light-sensitive screen with rods & cones"),
                StudyDiagramPart("Optic Nerve", "Carries electrical visual signals to brain")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(photosynthesis|prakash\s+sanshleshan)\b|प्रकाश\s*संश्लेषण""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Process of Photosynthesis",
            sceneHint = "clean 2D NCERT school textbook diagram of a potted/rooted green plant with bright yellow sun arrows hitting leaves (Light Energy), arrow into leaf for CO2, blue arrows up through roots for Water, arrow leaving leaf for Oxygen, and glucose/food in leaf",
            parts = listOf(
                StudyDiagramPart("Sunlight", "Light energy absorbed by chlorophyll"),
                StudyDiagramPart("Carbon Dioxide", "CO2 enters leaves via stomata"),
                StudyDiagramPart("Water", "H2O absorbed by roots from soil"),
                StudyDiagramPart("Chlorophyll", "Green pigment trapping solar energy"),
                StudyDiagramPart("Oxygen", "O2 released as by-product"),
                StudyDiagramPart("Glucose", "Food (C6H12O6) synthesized in leaves")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(digestive\s+system|pachan\s+tantra)\b|पाचन\s*तंत्र""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Human Digestive System",
            sceneHint = "clean 2D NCERT outline silhouette of human upper torso showing mouth/buccal cavity, straight oesophagus tube, reddish-brown triangular liver, J-shaped stomach, leaf-like yellow pancreas, coiled inner small intestine, thicker framed large intestine, and rectum",
            parts = listOf(
                StudyDiagramPart("Oesophagus", "Food pipe carrying food to stomach"),
                StudyDiagramPart("Liver", "Secretes bile to emulsify fats"),
                StudyDiagramPart("Stomach", "Churns food with HCl & pepsin"),
                StudyDiagramPart("Pancreas", "Secretes pancreatic enzymes & insulin"),
                StudyDiagramPart("Small Intestine", "Completes digestion & absorbs nutrients"),
                StudyDiagramPart("Large Intestine", "Absorbs water & forms waste")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(respiratory\s+system|human\s+lungs|shwasan\s+tantra)\b|श्वसन\s*तंत्र|फेफड़े""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "Human Respiratory System",
            sceneHint = "clean 2D NCERT diagram showing nasal cavity, pharynx, larynx, ringed vertical trachea splitting into two bronchi branching into bronchioles inside two pink spongy lungs, with dome-shaped muscular diaphragm beneath",
            parts = listOf(
                StudyDiagramPart("Nasal Cavity", "Filters, warms & moistens inhaled air"),
                StudyDiagramPart("Trachea", "Windpipe supported by cartilage rings"),
                StudyDiagramPart("Bronchi", "Two main branches entering left & right lungs"),
                StudyDiagramPart("Lungs", "Spongy organs housing tiny alveoli sacs"),
                StudyDiagramPart("Alveoli", "Site of O2/CO2 exchange with blood"),
                StudyDiagramPart("Diaphragm", "Muscular sheet driving breathing")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(water\s+cycle|hydrological|jal\s+chakra)\b|जल\s*चक्र""", RegexOption.IGNORE_CASE),
            subject = "Geography",
            title = "The Water Cycle",
            sceneHint = "clean 2D school textbook landscape cross-section diagram showing blue ocean/lake on right, green hills and mountain with snow & river on left, yellow sun at top, upward wavy arrows for Evaporation, clouds forming for Condensation, raindrops for Precipitation, tree upward arrow for Transpiration, and river arrow back to ocean for Collection",
            parts = listOf(
                StudyDiagramPart("Evaporation", "Water turns to vapour due to sun's heat"),
                StudyDiagramPart("Transpiration", "Water vapour released from plant leaves"),
                StudyDiagramPart("Condensation", "Vapour cools high up to form clouds"),
                StudyDiagramPart("Precipitation", "Water falls as rain, snow or hail"),
                StudyDiagramPart("Collection", "Surface runoff gathers in rivers & oceans")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(layers\s+of\s+(the\s+)?earth|earth.?s\s+interior|prithvi\s+ki\s+parat)\b|पृथ्वी\s*की\s*परतें""", RegexOption.IGNORE_CASE),
            subject = "Geography",
            title = "Internal Layers of the Earth",
            sceneHint = "clean 2D textbook cutaway sphere of Earth with one quarter wedge sliced open revealing four distinct concentric layers: thin brown/blue outer Crust, thick orange-red Mantle, yellow-orange liquid Outer Core, and bright white-yellow solid Inner Core",
            parts = listOf(
                StudyDiagramPart("Crust", "Thin solid outermost rocky layer"),
                StudyDiagramPart("Mantle", "Thick semi-solid silicate layer below crust"),
                StudyDiagramPart("Outer Core", "Liquid iron-nickel generating magnetic field"),
                StudyDiagramPart("Inner Core", "Dense solid iron-nickel centre")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(volcano|jwalamukhi)\b|ज्वालामुखी""", RegexOption.IGNORE_CASE),
            subject = "Geography",
            title = "Cross-Section of a Volcano",
            sceneHint = "clean 2D textbook cross-section of a conical stratovolcano with deep red magma chamber beneath earth crust, central vertical main vent rising to crater bowl at peak, lava flowing down slope, grey ash cloud rising above",
            parts = listOf(
                StudyDiagramPart("Magma Chamber", "Underground pool of molten rock"),
                StudyDiagramPart("Main Vent", "Central pipe carrying magma upward"),
                StudyDiagramPart("Crater", "Bowl-shaped opening at the summit"),
                StudyDiagramPart("Lava Flow", "Molten magma erupting onto surface"),
                StudyDiagramPart("Ash Cloud", "Volcanic ash & gases ejected into air")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(solar\s+system|saurmandal)\b|सौरमंडल""", RegexOption.IGNORE_CASE),
            subject = "Geography",
            title = "The Solar System",
            sceneHint = "clean 2D school textbook diagram on clean light-cream/white background with bright yellow Sun on left and 8 planets arranged on clean concentric elliptical orbit arcs: Mercury, Venus, Earth, Mars, Jupiter, ringed Saturn, Uranus, Neptune",
            parts = listOf(
                StudyDiagramPart("Sun", "Central star holding planets in orbit"),
                StudyDiagramPart("Inner Planets", "Mercury, Venus, Earth, Mars (rocky)"),
                StudyDiagramPart("Outer Planets", "Jupiter, Saturn, Uranus, Neptune (giants)"),
                StudyDiagramPart("Orbit", "Elliptical path of each planet around Sun")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(atom(ic)?\s*(structure|model)|bohr\s*(model|atom)|parmanu)\b|परमाणु""", RegexOption.IGNORE_CASE),
            subject = "Chemistry",
            title = "Structure of an Atom (Bohr Model)",
            sceneHint = "clean 2D NCERT textbook diagram of a carbon/neon Bohr atom with central tight cluster of red protons (+) and grey neutrons (0) forming the nucleus, surrounded by crisp concentric circular K and L electron shells with small blue electrons (-) marked clearly",
            parts = listOf(
                StudyDiagramPart("Nucleus", "Dense positively charged centre"),
                StudyDiagramPart("Proton (+)", "Positively charged particle in nucleus"),
                StudyDiagramPart("Neutron (0)", "Neutral particle in nucleus"),
                StudyDiagramPart("Electron (-)", "Negatively charged particle orbiting in shells"),
                StudyDiagramPart("Orbit / Shell", "Discrete energy level (K, L, M)")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(electrolysis|electrolytic\s+cell|vidyut\s+apghatan)\b|विद्युत\s*अपघटन""", RegexOption.IGNORE_CASE),
            subject = "Chemistry",
            title = "Electrolysis Apparatus",
            sceneHint = "clean 2D NCERT textbook diagram of a glass beaker filled with pale blue electrolyte solution, two vertical dark carbon electrode rods (Anode + on left, Cathode - on right) connected via wires to a battery symbol & switch above, tiny gas bubbles rising from electrodes",
            parts = listOf(
                StudyDiagramPart("Battery", "DC power source driving the reaction"),
                StudyDiagramPart("Anode (+)", "Positive electrode where oxidation occurs"),
                StudyDiagramPart("Cathode (-)", "Negative electrode where reduction occurs"),
                StudyDiagramPart("Electrolyte", "Ion-conducting aqueous/molten solution"),
                StudyDiagramPart("Switch", "Opens or closes the electric circuit")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(dna|double\s+helix)\b|डीएनए""", RegexOption.IGNORE_CASE),
            subject = "Biology",
            title = "DNA Double Helix Structure",
            sceneHint = "clean 2D flat textbook diagram of a twisted vertical DNA double helix ladder with two blue sugar-phosphate backbone ribbons and four flat-coloured horizontal complementary base-pair rungs (A-T and G-C) joined in middle",
            parts = listOf(
                StudyDiagramPart("Backbone", "Alternating sugar & phosphate strands"),
                StudyDiagramPart("Base Pair", "Complementary A-T and G-C rungs"),
                StudyDiagramPart("Hydrogen Bond", "Weak bond linking complementary bases"),
                StudyDiagramPart("Nucleotide", "Sugar + phosphate + nitrogenous base unit")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(electric\s+circuit|simple\s+circuit|ohm.?s\s+law\s+circuit|vidyut\s+paripath)\b|विद्युत\s*परिपथ""", RegexOption.IGNORE_CASE),
            subject = "Physics",
            title = "Simple Electric Circuit Diagram",
            sceneHint = "clean 2D NCERT schematic rectangular electric circuit diagram drawn in crisp thick black lines on pure white background: DC battery cell symbol at bottom, closed key/switch, series Ammeter circle (A), zig-zag Resistor (R) at top with parallel Voltmeter circle (V) across it, and arrows showing conventional current I",
            parts = listOf(
                StudyDiagramPart("Battery", "Supplies potential difference (V)"),
                StudyDiagramPart("Resistor (R)", "Opposes current flow"),
                StudyDiagramPart("Ammeter (A)", "Measures current in series"),
                StudyDiagramPart("Voltmeter (V)", "Measures voltage in parallel"),
                StudyDiagramPart("Switch (K)", "Controls ON/OFF state of circuit")
            )
        ),
        KnownDiagramEntry(
            pattern = Regex("""\b(layers\s+of\s+(the\s+)?atmosphere|atmosphere\s+layers|vayumandal)\b|वायुमंडल""", RegexOption.IGNORE_CASE),
            subject = "Geography",
            title = "Layers of the Atmosphere",
            sceneHint = "clean 2D vertical cross-section school textbook diagram from Earth's green curved surface at bottom upward through five horizontal soft-blue gradient bands: Troposphere (cloud), Stratosphere (ozone band), Mesosphere, Thermosphere, Exosphere (satellite)",
            parts = listOf(
                StudyDiagramPart("Troposphere", "Lowest layer where weather occurs"),
                StudyDiagramPart("Stratosphere", "Contains protective ozone layer"),
                StudyDiagramPart("Mesosphere", "Coldest layer where meteors burn"),
                StudyDiagramPart("Thermosphere", "Contains ionosphere & auroras"),
                StudyDiagramPart("Exosphere", "Outermost thin transition to space")
            )
        )
    )

    /** Builds a deterministic NCERT blueprint when no chat LLM is reachable (or as fallback). */
    fun buildFallbackBlueprint(decision: StudyImageDecision, rawPrompt: String): StudyDiagramBlueprint {
        if (!decision.allowed) {
            return StudyDiagramBlueprint(
                allowed = false,
                kind = decision.kind,
                subject = decision.subject,
                title = decision.title,
                needsLabels = false,
                parts = emptyList(),
                visualPrompt = "",
                rejectionReason = decision.rejectionReason
            )
        }
        val known = knownDiagrams.firstOrNull { it.pattern.containsMatchIn(rawPrompt) }
        if (known != null && decision.kind == StudyVisualKind.LABELED_DIAGRAM) {
            return StudyDiagramBlueprint(
                allowed = true,
                kind = StudyVisualKind.LABELED_DIAGRAM,
                subject = known.subject,
                title = known.title,
                needsLabels = true,
                parts = known.parts,
                visualPrompt = known.sceneHint
            )
        }
        val needsLabels = decision.kind == StudyVisualKind.LABELED_DIAGRAM ||
            decision.kind == StudyVisualKind.OPTICS_RAY
        return StudyDiagramBlueprint(
            allowed = true,
            kind = decision.kind,
            subject = decision.subject,
            title = decision.title,
            needsLabels = needsLabels,
            parts = emptyList(),
            visualPrompt = decision.cleanTopic
        )
    }

    /** Prompt sent to the user's connected Text LLM API to classify ambiguous topics & produce a crisp NCERT blueprint. */
    fun buildLlmBlueprintSystemPrompt(): String = """
You are a strict NCERT / school-college textbook diagram planner inside Smart Focus AI.
Given a user image request, reply with ONLY valid compact JSON (no markdown fences, no commentary).

RULE 1 — STRICTLY EDUCATIONAL ONLY:
Set "educational": true ONLY for study/academic subjects: Biology, Physics, Chemistry, Mathematics, Statistics, History, Geography, Civics/Polity, Economics, Commerce/Accountancy, Computer Science, Engineering, Languages/Grammar, Environmental Science, Psychology, Sociology, Agriculture, Medical/Law study.
Set "educational": false for wallpapers, entertainment, anime, cartoons, cars/bikes, gaming logos, celebrities, movies, superheroes, selfies, couples/romance, pets for fun, memes, aesthetic scenes, NSFW, or non-study art.

RULE 2 — VISUAL KIND:
- "MATH_GRAPH": math equation graphs, economics demand/supply curves, physics v-t/s-t/V-I curves, chemistry energy profile graphs (NO part-name labels — ONLY axes, numbers & equation/curve label).
- "LABELED_DIAGRAM": Biology/Chemistry/Physics/Geography/CS anatomical or apparatus diagrams that need part names with pointer lines (give 4 to 6 concise, accurate 1–3 word English textbook part names!).
- "TIMELINE": chronological History/Science events (provide 4–6 concise "timeline_events": [{"year":"1857","title":"...","detail":"..."}]).
- "FLOWCHART": ordered CS/Science algorithm or process steps (provide 4–7 concise "flowchart_nodes": [{"label":"...","type":"start|process|decision|end","yes":"...","no":"..."}]).
- "CONCEPT_DIAGRAM": maps, charts, historical/geographic visual concepts without dense part arrows.

JSON SCHEMA:
{
  "educational": true,
  "reason": "",
  "subject": "Biology",
  "kind": "LABELED_DIAGRAM",
  "title": "Short English Title (max 45 chars)",
  "needs_labels": true,
  "visual_prompt": "Concise English description of the clean 2D flat NCERT textbook illustration on solid pure white background (shape, layout, colors — NEVER photorealistic, NEVER 3D, NEVER dark background).",
  "parts": [
    {"name": "Guard Cells", "hint": "short 5-10 word NCERT function"}
  ],
  "timeline_events": [],
  "flowchart_nodes": [],
  "graph": null
}

If kind is "MATH_GRAPH" and there are conceptual curves (like demand & supply, velocity-time, exothermic reaction, etc.), optionally fill "graph":
{
  "x_label": "Quantity",
  "y_label": "Price",
  "x_min": 0, "x_max": 10, "y_min": 0, "y_max": 10,
  "show_numbers": true,
  "equations": [],
  "curves": [{"label": "Demand (D)", "points": [[1,9],[5,5],[9,1]], "dashed": false}],
  "markers": [{"x": 5, "y": 5, "label": "E (5,5)"}]
}
Keep all text concise and 100% scientifically/mathematically accurate.
""".trim()

    /** Parses the LLM's JSON blueprint safely (strips `<think>` blocks and markdown code fences). */
    fun parseBlueprintJson(rawText: String, fallback: StudyImageDecision): StudyDiagramBlueprint? = runCatching {
        val cleaned = rawText
            .replace(Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""```(?:json)?\s*""", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = JSONObject(cleaned.substring(start, end + 1))

        val educational = obj.optBoolean("educational", fallback.allowed)
        val reason = obj.optString("reason").trim()
        if (!educational) {
            return StudyDiagramBlueprint(
                allowed = false,
                kind = StudyVisualKind.CONCEPT_DIAGRAM,
                subject = "Non-Study",
                title = fallback.title,
                needsLabels = false,
                parts = emptyList(),
                visualPrompt = "",
                rejectionReason = reason.ifBlank { "Yeh padhai-likhai (study/academic) ka topic nahi hai." }
            )
        }

        val kindStr = obj.optString("kind").trim().uppercase(Locale.US)
        val kind = when (kindStr) {
            "MATH_GRAPH", "GRAPH" -> StudyVisualKind.MATH_GRAPH
            "OPTICS_RAY", "RAY_DIAGRAM" -> StudyVisualKind.OPTICS_RAY
            "TIMELINE" -> StudyVisualKind.TIMELINE
            "FLOWCHART" -> StudyVisualKind.FLOWCHART
            "CONCEPT_DIAGRAM", "MAP" -> StudyVisualKind.CONCEPT_DIAGRAM
            "LABELED_DIAGRAM" -> StudyVisualKind.LABELED_DIAGRAM
            else -> fallback.kind
        }
        val subject = obj.optString("subject").trim().ifBlank { fallback.subject }.take(32)
        val title = obj.optString("title").trim().ifBlank { fallback.title }.take(64)
        val needsLabels = obj.optBoolean("needs_labels", kind == StudyVisualKind.LABELED_DIAGRAM) &&
            kind != StudyVisualKind.MATH_GRAPH
        val visualPrompt = obj.optString("visual_prompt").trim().ifBlank { fallback.cleanTopic }.take(600)

        val parts = mutableListOf<StudyDiagramPart>()
        val partsArr = obj.optJSONArray("parts")
        if (partsArr != null && kind != StudyVisualKind.MATH_GRAPH) {
            for (i in 0 until min(partsArr.length(), 8)) {
                val item = partsArr.optJSONObject(i)
                val name = (item?.optString("name") ?: partsArr.optString(i)).trim().take(28)
                val hint = item?.optString("hint").orEmpty().trim().take(90)
                if (name.isNotBlank() && parts.none { it.name.equals(name, ignoreCase = true) }) {
                    parts.add(StudyDiagramPart(name, hint))
                }
            }
        }

        val events = mutableListOf<TimelineEventSpec>()
        val evArr = obj.optJSONArray("timeline_events")
        if (evArr != null) {
            for (i in 0 until min(evArr.length(), 7)) {
                val e = evArr.optJSONObject(i) ?: continue
                val yr = e.optString("year").trim().take(18)
                val t = e.optString("title").trim().take(42)
                val d = e.optString("detail").trim().take(72)
                if (yr.isNotBlank() && t.isNotBlank()) events.add(TimelineEventSpec(yr, t, d))
            }
        }

        val nodes = mutableListOf<FlowchartNodeSpec>()
        val nArr = obj.optJSONArray("flowchart_nodes")
        if (nArr != null) {
            for (i in 0 until min(nArr.length(), 7)) {
                val n = nArr.optJSONObject(i) ?: continue
                val lbl = n.optString("label").trim().take(44)
                val tp = n.optString("type", "process").trim().lowercase(Locale.US)
                val yn = n.optString("yes").trim().take(16)
                val nn = n.optString("no").trim().take(16)
                if (lbl.isNotBlank()) nodes.add(FlowchartNodeSpec(lbl, tp, yn, nn))
            }
        }

        val graphObj = obj.optJSONObject("graph")
        val graphSpec = if (graphObj != null) {
            val xLabel = graphObj.optString("x_label", "X").trim().ifBlank { "X" }.take(24)
            val yLabel = graphObj.optString("y_label", "Y").trim().ifBlank { "Y" }.take(24)
            val xMin = graphObj.optDouble("x_min", -6.0).takeIf { it.isFinite() } ?: -6.0
            val xMax = graphObj.optDouble("x_max", 6.0).takeIf { it.isFinite() && it > xMin } ?: (xMin + 12.0)
            val yMin = graphObj.optDouble("y_min", -6.0).takeIf { it.isFinite() } ?: -6.0
            val yMax = graphObj.optDouble("y_max", 6.0).takeIf { it.isFinite() && it > yMin } ?: (yMin + 12.0)
            val showNums = graphObj.optBoolean("show_numbers", true)
            val eqList = mutableListOf<String>()
            val eqArr = graphObj.optJSONArray("equations")
            if (eqArr != null) {
                for (i in 0 until min(eqArr.length(), 3)) {
                    val es = eqArr.optString(i).trim()
                    if (es.isNotBlank()) eqList.add(es)
                }
            }
            val curves = mutableListOf<ConceptualCurveSpec>()
            val cArr = graphObj.optJSONArray("curves")
            if (cArr != null) {
                for (i in 0 until min(cArr.length(), 4)) {
                    val c = cArr.optJSONObject(i) ?: continue
                    val lbl = c.optString("label").trim().take(32)
                    val dashed = c.optBoolean("dashed", false)
                    val ptsArr = c.optJSONArray("points") ?: continue
                    val pts = mutableListOf<Pair<Double, Double>>()
                    for (j in 0 until min(ptsArr.length(), 60)) {
                        val pt = ptsArr.optJSONArray(j) ?: continue
                        if (pt.length() >= 2) {
                            val px = pt.optDouble(0, Double.NaN)
                            val py = pt.optDouble(1, Double.NaN)
                            if (px.isFinite() && py.isFinite()) pts.add(px to py)
                        }
                    }
                    if (pts.size >= 2) curves.add(ConceptualCurveSpec(lbl, pts, dashed))
                }
            }
            val markers = mutableListOf<Triple<Double, Double, String>>()
            val mArr = graphObj.optJSONArray("markers")
            if (mArr != null) {
                for (i in 0 until min(mArr.length(), 6)) {
                    val m = mArr.optJSONObject(i) ?: continue
                    val mx = m.optDouble("x", Double.NaN)
                    val my = m.optDouble("y", Double.NaN)
                    val ml = m.optString("label").trim().take(24)
                    if (mx.isFinite() && my.isFinite()) markers.add(Triple(mx, my, ml))
                }
            }
            if (curves.isNotEmpty() || eqList.isNotEmpty()) {
                ConceptualGraphSpec(title, xLabel, yLabel, xMin, xMax, yMin, yMax, showNums, curves, eqList, markers)
            } else null
        } else null

        StudyDiagramBlueprint(
            allowed = true,
            kind = kind,
            subject = subject,
            title = title,
            needsLabels = needsLabels,
            parts = parts,
            visualPrompt = visualPrompt,
            timelineEvents = events,
            flowchartNodes = nodes,
            curveGraphSpec = graphSpec
        )
    }.getOrNull()

    /**
     * Exact normalized `[0.0..1.0]` anatomical/diagram part anchor returned by Vision-LLM so
     * Android [Canvas] draws **100% exact-spelling real-font labels** and straight dot-anchored
     * pointer lines onto a text-free AI textbook illustration (eliminating diffusion text typos).
     */
    fun buildVisionAnchorPrompt(title: String, parts: List<StudyDiagramPart>): String {
        val listText = parts.take(8).joinToString("\n") { "- ${it.name}" }
        return """You are a precise science textbook diagram labeler inspecting a clean unlabeled 2D diagram of "$title".
Locate the EXACT visual center of each visible part below in normalized image coordinates where x=0.0 is left edge, x=1.0 is right edge, y=0.0 is top edge, y=1.0 is bottom edge.
Parts to locate (use these EXACT spellings only):
$listText

Respond with STRICT JSON ONLY (no markdown, no explanation):
{"anchors":[{"name":"Exact Part Name","x":0.42,"y":0.35}]}
Rules:
- Omit any part that is NOT clearly visible inside the illustration.
- Pick a point strictly INSIDE the actual organ/structure (not on blank white margin).
- Copy each "name" character-for-character from the list above.""".trimIndent()
    }

    /**
     * Parses Vision-LLM JSON into verified [AnchoredDiagramLabel]s, mapping every name back to the
     * canonical spelling in [allowedParts] so zero typos can ever appear on the rendered plate.
     */
    fun parseVisionAnchorsJson(
        rawText: String,
        allowedParts: List<StudyDiagramPart>
    ): List<AnchoredDiagramLabel> {
        if (rawText.isBlank() || allowedParts.isEmpty()) return emptyList()
        val stripped = rawText
            .replace(Regex("""<(?:think|thought|reasoning)>[\s\S]*?</(?:think|thought|reasoning)>""", RegexOption.IGNORE_CASE), "")
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        val obj = runCatching { JSONObject(stripped.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        val arr = obj.optJSONArray("anchors") ?: obj.optJSONArray("labels") ?: obj.optJSONArray("parts") ?: return emptyList()

        fun normKey(s: String) = s.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val canonicalByNorm = allowedParts.associateBy { normKey(it.name) }
        val seen = mutableSetOf<String>()
        val out = mutableListOf<AnchoredDiagramLabel>()

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawName = item.optString("name", "").ifBlank { item.optString("label", "") }.trim()
            if (rawName.isEmpty()) continue
            val key = normKey(rawName)
            val matched = canonicalByNorm[key]
                ?: allowedParts.firstOrNull {
                    val nk = normKey(it.name)
                    nk.length >= 4 && (nk.contains(key) || key.contains(nk))
                }
                ?: continue
            if (!seen.add(matched.name)) continue

            var x = item.optDouble("x", Double.NaN)
            var y = item.optDouble("y", Double.NaN)
            if (!x.isFinite() || !y.isFinite()) continue
            // Tolerate 0..100 or 0..1000 percentage/grid outputs returned by some vision models
            if (x > 1.0 && x <= 100.0 && y >= 0.0 && y <= 100.0) {
                x /= 100.0; y /= 100.0
            } else if (x > 100.0 && x <= 1000.0 && y >= 0.0 && y <= 1000.0) {
                x /= 1000.0; y /= 1000.0
            }
            if (x !in 0.05..0.95 || y !in 0.05..0.95) continue
            out.add(AnchoredDiagramLabel(matched.name, x.toFloat(), y.toFloat()))
            if (out.size >= 8) break
        }
        return out
    }

    /**
     * Builds a **flat 2D NCERT school textbook style** prompt tailored to the provider.
     * - Explicitly strips photorealism, 3D rendering, glossy/ultra-HD photography & dark backgrounds.
     * - When [textFreeIllustration] is `true` (default for diffusion models like FLUX.1-schnell,
     *   SDXL, Phoenix, Hugging Face & Pollinations), asks for a **100% unlabeled, ZERO-TEXT**
     *   2D diagram so AI models never produce misspelled/garbled scientific words; our Android
     *   `Canvas` compositor then draws real crisp system-font labels & pointer lines!
     * - For `LABELED_DIAGRAM` with `textFreeIllustration = false`: requests exact quoted part names
     *   with straight thin black pointer lines.
     * - For `MATH_GRAPH`: requests **ONLY numbers, coordinate axes, grid & equation** (zero part labels!).
     */
    fun composeImageApiPrompt(
        blueprint: StudyDiagramBlueprint,
        compactLabels: Boolean = true,
        textFreeIllustration: Boolean = false
    ): String {
        val core = blueprint.visualPrompt.trim().ifBlank { blueprint.title }
        return when (blueprint.kind) {
            StudyVisualKind.MATH_GRAPH -> buildString {
                append("Simple clean 2D school mathematics textbook coordinate graph on pure solid white graph-paper background (#FFFFFF). ")
                append("Plot ONLY: ${blueprint.title} ($core). ")
                append("Thin light-gray square grid lines, crisp black horizontal X-axis and vertical Y-axis with arrowheads, neat readable black tick numbers and equation text. ")
                append("Smooth vivid blue plotted curve. ")
                append("Do NOT add decorative part-name boxes or long text descriptions — show ONLY axes, numbers, and the equation. ")
                append("Flat 2D vector style, NOT photorealistic, NOT 3D render, no shadows, no dark background, no watermark.")
            }

            StudyVisualKind.LABELED_DIAGRAM, StudyVisualKind.OPTICS_RAY -> buildString {
                if (textFreeIllustration) {
                    append("CRITICAL RULE — COMPLETELY UNLABELED DIAGRAM: absolutely NO text, NO words, NO letters, NO numbers, NO labels, NO titles, NO captions, NO pointer lines, NO arrows, NO callout boxes, NO watermark anywhere in the image. Pure clean illustration only. ")
                }
                append("Clean simple 2D NCERT school textbook scientific line-art diagram of ${blueprint.title}: $core. ")
                append("Style: flat 2D vector educational illustration centered on pure solid white background (#FFFFFF), crisp uniform black ink outlines, distinct soft pastel flat colours for each anatomical/structural part, clear padding around the figure. ")
                append("NOT photorealistic, NOT 3D render, NOT glossy, NOT microscope photograph, NOT cinematic, no shadows, no decorative scenery. ")
                if (textFreeIllustration) {
                    val partHints = blueprint.parts.take(6).joinToString(", ") { it.name }
                    if (partHints.isNotBlank()) {
                        append("Clearly draw these distinct structural parts with clean separated outlines (no labels/text): $partHints. ")
                    }
                } else if (blueprint.needsLabels) {
                    val limit = if (compactLabels) 6 else 8
                    val selectedParts = blueprint.parts.take(limit)
                    if (selectedParts.isNotEmpty()) {
                        val quoted = selectedParts.joinToString(", ") {
                            val label = if (compactLabels) it.name.uppercase(Locale.US) else it.name
                            "\"$label\""
                        }
                        append("Accurately label each visible part using thin straight horizontal black pointer lines ending with a small dot directly on the part, with large crisp bold black sans-serif English textbook labels in the white side margins reading exactly: $quoted. ")
                        append("Keep every pointer line non-overlapping, neat, and spelled accurately character-for-character with zero typos. ")
                    } else {
                        append("Include 4 to 6 key accurate part names written in clear bold black sans-serif English textbook font in the white side margins, each connected to its exact part by a thin straight black pointer line with a dot at the tip. ")
                    }
                }
                append("No watermark, no cluttered paragraphs, clean exam-notebook revision diagram.")
            }

            StudyVisualKind.TIMELINE -> buildString {
                if (textFreeIllustration) {
                    append("COMPLETELY UNLABELED graphic — NO text, NO words, NO letters, NO labels, NO watermark. ")
                }
                append("Clean simple 2D school textbook horizontal chronological timeline diagram of ${blueprint.title}: $core. ")
                append("Pure solid white background (#FFFFFF), crisp black line with coloured circular year nodes, short vertical connector lines. ")
                if (!textFreeIllustration) {
                    append("Bold readable English year headings and concise accurately spelled labels. ")
                }
                append("Flat 2D vector educational graphic, NOT photorealistic, NOT 3D, no clutter, no watermark.")
            }

            StudyVisualKind.FLOWCHART -> buildString {
                if (textFreeIllustration) {
                    append("COMPLETELY UNLABELED graphic — NO text, NO words, NO letters, NO labels, NO watermark. ")
                }
                append("Clean simple 2D school textbook vertical flowchart diagram of ${blueprint.title}: $core. ")
                append("Pure solid white background (#FFFFFF), neat flat pastel geometric boxes (oval Start/End, rectangles for steps, diamond for decision) with dark black outlines, crisp straight downward arrows. ")
                if (!textFreeIllustration) {
                    append("Clean bold accurately spelled English labels inside each box. ")
                }
                append("Flat 2D vector diagram, NOT photorealistic, NOT 3D, no watermark.")
            }

            StudyVisualKind.CONCEPT_DIAGRAM -> buildString {
                if (textFreeIllustration) {
                    append("COMPLETELY UNLABELED illustration — absolutely NO text, NO words, NO letters, NO labels, NO arrows, NO watermark. ")
                }
                append("Clean simple 2D NCERT school textbook educational diagram of ${blueprint.title}: $core. ")
                append("Pure solid white background (#FFFFFF), flat 2D vector line-art with crisp black outlines, soft pastel flat fills. ")
                if (!textFreeIllustration) {
                    append("Clear minimal accurately spelled English labels where appropriate with neat pointer lines. ")
                }
                append("NOT photorealistic, NOT 3D render, NOT ultra-HD photography, no shadows, no watermark.")
            }
        }.trim().take(1_600)
    }

    /** Formats a helpful textbook caption under the generated image (minimal for graphs, exact parts list for diagrams). */
    fun buildDiagramCaptionMarkdown(
        blueprint: StudyDiagramBlueprint,
        resolutionLabel: String,
        extraSummary: String = ""
    ): String = buildString {
        append("**${blueprint.title}** *(${blueprint.subject} · $resolutionLabel)*")
        if (extraSummary.isNotBlank()) {
            append("\n\n").append(extraSummary.trim())
        }
        if (blueprint.kind == StudyVisualKind.LABELED_DIAGRAM && blueprint.parts.isNotEmpty()) {
            append("\n\n**Key Parts (Exact Labels):**\n")
            blueprint.parts.forEachIndexed { idx, p ->
                if (p.hint.isNotBlank()) {
                    appendLine("${idx + 1}. **${p.name}** — ${p.hint}")
                } else {
                    appendLine("${idx + 1}. **${p.name}**")
                }
            }
        }
    }.trim()
}

// =================================================================================================
// PURE KOTLIN MATH EXPRESSION PARSER & EQUATION EXTRACTOR (100% JVM unit-testable)
// =================================================================================================

internal enum class GraphInequality(val symbol: String, val isStrict: Boolean) {
    NONE("=", false),
    GT(">", true),
    GTE("≥", false),
    LT("<", true),
    LTE("≤", false)
}

internal data class GraphCurveColor(
    val argb: Long,
    val name: String,
    val dot: String
)

/** 8 vivid, distinct, high-contrast colorblind-friendly colors so every equation line stands out. */
internal val GRAPH_CURVE_COLORS: List<GraphCurveColor> = listOf(
    GraphCurveColor(0xFF1D4ED8L, "Blue", "🔵"),
    GraphCurveColor(0xFFDC2626L, "Red", "🔴"),
    GraphCurveColor(0xFF059669L, "Green", "🟢"),
    GraphCurveColor(0xFF7C3AEDL, "Violet", "🟣"),
    GraphCurveColor(0xFFD97706L, "Orange", "🟠"),
    GraphCurveColor(0xFF0891B2L, "Teal", "🔷"),
    GraphCurveColor(0xFFDB2777L, "Magenta", "🩷"),
    GraphCurveColor(0xFF4338CAL, "Indigo", "🟦")
)

internal data class ParsedGraphBlock(
    val title: String,
    val equations: List<ParsedMathEquation>,
    val sketchStyle: Boolean = false,
    val xMin: Double? = null,
    val xMax: Double? = null,
    val yMin: Double? = null,
    val yMax: Double? = null
)

internal sealed class ParsedMathEquation {
    abstract val displayLabel: String

    /** Explicit function y = f(x) (or inequality y ≥ f(x), y < f(x), ...). */
    data class ExplicitY(
        override val displayLabel: String,
        val expr: String,
        val usesTrig: Boolean = false,
        val inequality: GraphInequality = GraphInequality.NONE
    ) : ParsedMathEquation()

    /** Explicit vertical relation x = f(y) (e.g. `x = 3`, `x = y^2`, `x >= 2`). */
    data class ExplicitX(
        override val displayLabel: String,
        val expr: String,
        val inequality: GraphInequality = GraphInequality.NONE
    ) : ParsedMathEquation()

    /** Implicit 2D curve F(x, y) = 0 (e.g. circle `x^2 + y^2 = 25`, ellipse, hyperbola). */
    data class ImplicitXY(
        override val displayLabel: String,
        val lhsExpr: String,
        val rhsExpr: String,
        val suggestedSpan: Double = 8.0,
        val inequality: GraphInequality = GraphInequality.NONE
    ) : ParsedMathEquation()
}

internal object MathExprParser {

    /** Normalizes Unicode & common LaTeX math symbols (`²`, `√`, `−`, `\frac{a}{b}`, `\sin`, `π`) into ASCII parser form. */
    fun normalizeMathText(raw: String): String {
        var s = raw
            .replace("$$", " ")
            .replace("$", " ")
            .replace("\\(", " ")
            .replace("\\)", " ")
            .replace("\\[", " ")
            .replace("\\]", " ")
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\cdot", "*")
            .replace("\\times", "*")
            .replace("\\div", "/")
            .replace("\\pi", "pi")
            .replace("\\leq", "<=")
            .replace("\\le", "<=")
            .replace("\\geq", ">=")
            .replace("\\ge", ">=")
            .replace("\\pm", "±")
            .replace('−', '-')
            .replace('–', '-')
            .replace('—', '-')
            .replace('×', '*')
            .replace('·', '*')
            .replace('÷', '/')
            .replace("≤", "<=")
            .replace("≥", ">=")
            .replace("⁰", "^0")
            .replace("¹", "^1")
            .replace("²", "^2")
            .replace("³", "^3")
            .replace("⁴", "^4")
            .replace("⁵", "^5")
            .replace("⁶", "^6")
            .replace("⁷", "^7")
            .replace("⁸", "^8")
            .replace("⁹", "^9")
            .replace("π", "pi")
            .replace("√(", "sqrt(")
            .replace(Regex("""√([a-zA-Z0-9.]+)"""), "sqrt($1)")
            .replace(Regex("""\\(sin|cos|tan|csc|sec|cot|log|ln|exp|sqrt|cbrt|abs)\b"""), "$1")
        // Convert simple LaTeX \frac{a}{b} -> ((a)/(b))
        var fracGuard = 0
        val fracRegex = Regex("""\\d?frac\s*\{([^{}]+)\}\s*\{([^{}]+)\}""")
        while (fracRegex.containsMatchIn(s) && fracGuard++ < 8) {
            s = fracRegex.replace(s) { m -> "((${m.groupValues[1]})/(${m.groupValues[2]}))" }
        }
        // Convert \sqrt{a} or sqrt{a} -> sqrt(a) and ^{a} -> ^(a)
        s = s.replace(Regex("""sqrt\s*\{([^{}]+)\}"""), "sqrt($1)")
            .replace(Regex("""\^\s*\{([^{}]+)\}"""), "^($1)")
            .replace("{", "(")
            .replace("}", ")")
        // Replace simple paired absolute value bars |expr| → abs(expr)
        var guard = 0
        while (s.contains('|') && guard < 8) {
            val first = s.indexOf('|')
            val second = s.indexOf('|', first + 1)
            if (second <= first) break
            s = s.substring(0, first) + "abs(" + s.substring(first + 1, second) + ")" + s.substring(second + 1)
            guard++
        }
        return s.trim()
    }

    /** Evaluates an expression [rawExpr] with variable bindings (`x`, `y`). Returns `Double.NaN` if invalid/undefined. */
    fun eval(rawExpr: String, x: Double = 0.0, y: Double = 0.0): Double {
        val tokens = tokenize(normalizeMathText(rawExpr)) ?: return Double.NaN
        if (tokens.isEmpty()) return Double.NaN
        val p = Parser(tokens, x, y)
        val v = p.parseExpression()
        if (p.pos != tokens.size || !v.isFinite()) return Double.NaN
        return v
    }

    /** Extracts 1 to 6 plottable equations / inequalities from a natural English / Hinglish / Hindi prompt. */
    fun extractEquations(rawPrompt: String, maxEquations: Int = 6): List<ParsedMathEquation> {
        val limit = maxEquations.coerceIn(1, 8)
        val norm = normalizeMathText(rawPrompt)
        val eqCandidates = mutableListOf<Triple<String, String, GraphInequality>>()

        // Strip common equation numbering prefixes like "(1)", "Eq 1:", "1.", "•", "-"
        val cleanedNorm = norm
            .replace(Regex("""(?m)^\s*(?:[-*•]|(?:\(\d+\)|eq\.?\s*\d+|\d+[).:])\s*)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\(\s*[1-6]\s*\)\s*(?=[a-zA-Z0-9(+-])"""), " ; ")
            .replace(Regex("""\beq(?:uation)?\.?\s*[1-6]\s*[:\-]\s*""", RegexOption.IGNORE_CASE), " ; ")

        val mathCharClass = """[0-9a-zA-Z_+\-*/^().,±\s]"""
        val relRegex = Regex("""($mathCharClass{1,45})(<=|>=|!=|=|<|>)($mathCharClass{1,70})""")

        val chunks = cleanedNorm.split(
            Regex("""[;,\n&]|\b(and|aur|or|vs|versus|tatha|evam|with|for|ka\s+graph|ki\s+graph|graph\s+of|graph\s+banao|graph\s+ka\s+sketch|sketch\s+of|sketch\s+banao|plot|draw|sketch|banao|bana\s*do|solve|then|also|bhi|dono)\b|और|तथा|का\s*ग्राफ|बनाओ|बना\s*दो""", RegexOption.IGNORE_CASE)
        )
        for (chunk in chunks) {
            val trimmed = chunk.trim()
            if (trimmed.isEmpty()) continue
            val m = relRegex.find(trimmed) ?: continue
            val opStr = m.groupValues[2]
            if (opStr == "!=") continue
            val ineq = when (opStr) {
                ">=" -> GraphInequality.GTE
                "<=" -> GraphInequality.LTE
                ">" -> GraphInequality.GT
                "<" -> GraphInequality.LT
                else -> GraphInequality.NONE
            }
            val lhsRaw = stripLeadingProse(m.groupValues[1])
            val rhsRaw = stripTrailingProse(m.groupValues[3])
            if (lhsRaw.isNotBlank() && rhsRaw.isNotBlank()) {
                if (rhsRaw.contains('±')) {
                    eqCandidates.add(Triple(lhsRaw, rhsRaw.replace("±", "+"), ineq))
                    eqCandidates.add(Triple(lhsRaw, rhsRaw.replace("±", "-"), ineq))
                } else {
                    eqCandidates.add(Triple(lhsRaw, rhsRaw, ineq))
                }
            }
        }

        val results = mutableListOf<ParsedMathEquation>()
        fun addUnique(eq: ParsedMathEquation?) {
            if (eq == null || results.size >= limit) return
            val key = eq.displayLabel.replace(" ", "").lowercase(Locale.US)
            if (results.none { it.displayLabel.replace(" ", "").lowercase(Locale.US) == key }) {
                results.add(eq)
            }
        }

        for ((lhs, rhs, ineq) in eqCandidates) {
            if (results.size >= limit) break
            addUnique(parseSingleEquation(lhs, rhs, ineq))
        }

        // Also handle shorthand without '=' like "graph of sin(x) and cos(x)", "plot x^2 - 4x + 3 and 2x + 1"
        if (results.isEmpty()) {
            val funcRegex = Regex(
                """\b((?:[+\-]?\s*\d*\.?\d*\s*\*?\s*)?(?:sin|cos|tan|csc|sec|cot|log|ln|sqrt|cbrt|exp|abs)\s*\(\s*[0-9x+\-*/^.\spi]+\s*\)(?:\s*[+\-*/^]\s*[0-9x.+\-()a-zA-Z]+)*)""",
                RegexOption.IGNORE_CASE
            )
            for (chunk in chunks) {
                if (results.size >= limit) break
                val bare = funcRegex.find(chunk)?.groupValues?.get(1)?.trim()
                if (!bare.isNullOrBlank() && bare.contains('x', ignoreCase = true) && isValidExprOfX(bare)) {
                    val trig = containsTrig(bare)
                    addUnique(ParsedMathEquation.ExplicitY("y = ${prettyLabel(bare)}", bare, trig))
                    continue
                }
                val poly = Regex("""((?:[+\-]?\s*\d*\.?\d*\s*\*?\s*(?<![a-zA-Z])x(?![a-zA-Z])\s*(?:\^\s*\d+)?)(?:\s*[+\-]\s*(?:\d*\.?\d*\s*\*?\s*(?<![a-zA-Z])x(?![a-zA-Z])(?:\s*\^\s*\d+)?|\d+\.?\d*))*)""")
                    .findAll(chunk)
                    .map { it.value.trim() }
                    .firstOrNull {
                        it.contains('^') ||
                            (Regex("""(?<![a-zA-Z])x(?![a-zA-Z])""").containsMatchIn(it) && (it.contains('+') || it.contains('-')))
                    }
                if (!poly.isNullOrBlank() && isValidExprOfX(poly)) {
                    addUnique(ParsedMathEquation.ExplicitY("y = ${prettyLabel(poly)}", poly, false))
                }
            }
        }
        return results
    }

    /**
     * Extracts equations from [currentPrompt] first; if none are present (e.g. follow-up like
     * `"iska graph ka sketch banao"` or `"dono equation plot karo"`), scans the most recent
     * chat messages so follow-up graph requests always plot the ACTUAL equations from the thread!
     */
    fun extractEquationsWithHistory(
        currentPrompt: String,
        recentMessages: List<GuruChatMessage>,
        maxEquations: Int = 6
    ): List<ParsedMathEquation> {
        val direct = extractEquations(currentPrompt, maxEquations = maxEquations)
        if (direct.isNotEmpty()) return direct
        val backWindow = recentMessages.takeLast(6).asReversed()
        // Prefer the most recent user equations, then inspect the assistant's graph blocks and text.
        for (msg in backWindow) {
            if (msg.isUser && msg.text.trim() != currentPrompt.trim()) {
                val eqs = extractEquations(msg.text, maxEquations = maxEquations)
                if (eqs.isNotEmpty()) return eqs
            }
        }
        for (msg in backWindow) {
            if (!msg.isUser) {
                val graphFence = Regex("""```(?:graph|plot)\s*\n([\s\S]*?)```""", RegexOption.IGNORE_CASE)
                    .find(msg.text)?.groupValues?.get(1)
                if (!graphFence.isNullOrBlank()) {
                    val blockEqs = parseGraphCodeBlock(graphFence).equations
                    if (blockEqs.isNotEmpty()) return blockEqs.take(maxEquations)
                }
            }
        }
        for (msg in backWindow) {
            if (!msg.isUser) {
                val eqs = extractEquations(msg.text, maxEquations = minOf(maxEquations, 4))
                if (eqs.isNotEmpty()) return eqs
            }
        }
        return emptyList()
    }

    /** Parses a fenced ```graph or ```plot Markdown block emitted by the AI Tutor. */
    fun parseGraphCodeBlock(rawBlock: String): ParsedGraphBlock {
        var title = ""
        var sketch = false
        var xMin: Double? = null
        var xMax: Double? = null
        var yMin: Double? = null
        var yMax: Double? = null
        val eqLines = mutableListOf<String>()

        for (rawLine in rawBlock.replace("\r\n", "\n").lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val lower = line.lowercase(Locale.US)
            when {
                lower.startsWith("title:") -> title = line.substringAfter(':').trim()
                lower.startsWith("style:") -> sketch = lower.contains("sketch") || lower.contains("notebook")
                lower.startsWith("xmin:") -> xMin = line.substringAfter(':').trim().toDoubleOrNull()
                lower.startsWith("xmax:") -> xMax = line.substringAfter(':').trim().toDoubleOrNull()
                lower.startsWith("ymin:") -> yMin = line.substringAfter(':').trim().toDoubleOrNull()
                lower.startsWith("ymax:") -> yMax = line.substringAfter(':').trim().toDoubleOrNull()
                else -> eqLines.add(line)
            }
        }
        val equations = extractEquations(eqLines.joinToString("\n"), maxEquations = 6)
        return ParsedGraphBlock(
            title = title,
            equations = equations,
            sketchStyle = sketch,
            xMin = xMin,
            xMax = xMax,
            yMin = yMin,
            yMax = yMax
        )
    }

    private fun stripLeadingProse(raw: String): String {
        val s = raw.trim()
        // Keep trailing contiguous math expression ending at '='
        val tokens = s.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val kept = mutableListOf<String>()
        for (t in tokens.asReversed()) {
            if (isMathTokenWord(t)) {
                kept.add(t)
            } else {
                break
            }
        }
        return kept.asReversed().joinToString(" ").trim()
    }

    private fun stripTrailingProse(raw: String): String {
        val s = raw.trim()
        val tokens = s.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val kept = mutableListOf<String>()
        for (t in tokens) {
            if (isMathTokenWord(t)) {
                kept.add(t)
            } else {
                break
            }
        }
        return kept.joinToString(" ").trim().trimEnd('.')
    }

    private val allowedMathIdents = setOf(
        "x", "y", "f", "g", "h", "pi", "e",
        "sin", "cos", "tan", "csc", "sec", "cot",
        "asin", "acos", "atan", "sinh", "cosh", "tanh",
        "sqrt", "cbrt", "abs", "log", "ln", "exp", "floor", "ceil"
    )

    private fun isMathTokenWord(word: String): Boolean {
        val clean = word.trimEnd('.', ',', ';', '?', '!')
        if (clean.isEmpty()) return false
        if (clean.any { it !in '0'..'9' && it !in 'a'..'z' && it !in 'A'..'Z' && it !in "+-*/^().±" }) return false
        val idents = Regex("""[a-zA-Z]+""").findAll(clean).map { it.value.lowercase(Locale.US) }.toList()
        if (idents.isEmpty()) return true
        return idents.all { id ->
            id in allowedMathIdents ||
                // Allow implicit multiplication like "xy" or "ex" or "pix" or "sinx"
                Regex("""^(sin|cos|tan|log|ln|sqrt|exp|abs|pi|e)?[xy]+$""").matches(id)
        }
    }

    private fun flipInequality(ineq: GraphInequality): GraphInequality = when (ineq) {
        GraphInequality.GT -> GraphInequality.LT
        GraphInequality.GTE -> GraphInequality.LTE
        GraphInequality.LT -> GraphInequality.GT
        GraphInequality.LTE -> GraphInequality.GTE
        GraphInequality.NONE -> GraphInequality.NONE
    }

    /** Conservative affine check: sampling alone can misclassify a nonlinear relation whose
     * values happen to agree at the probe points. Only sums of linear x/y terms qualify. */
    private fun isClearlyAffineExpression(raw: String): Boolean {
        val normalized = normalizeMathText(raw).replace(" ", "").lowercase(Locale.US)
        val term = Regex("""(?:(?:\d+(?:\.\d*)?|\.\d+)\*?)?[xy]|(?:\d+(?:\.\d*)?|\.\d+)""")
        val terms = normalized.split(Regex("""(?=[+\-])""")).filter { it.isNotEmpty() }
        return terms.isNotEmpty() && terms.all { term.matches(it.removePrefix("+").removePrefix("-")) }
    }

    private fun parseSingleEquation(
        rawLhs: String,
        rawRhs: String,
        inequality: GraphInequality = GraphInequality.NONE
    ): ParsedMathEquation? {
        val lhs = rawLhs.trim()
        val rhs = rawRhs.trim()
        if (lhs.isEmpty() || rhs.isEmpty()) return null
        val lhsLower = lhs.replace(" ", "").lowercase(Locale.US)
        val rhsLower = rhs.replace(" ", "").lowercase(Locale.US)
        val sym = inequality.symbol

        // Skip trivial non-equation text or pure constant identities like "x = 2" in word solutions? Keep "x = 2" vertical line!
        if (!lhsLower.contains('x') && !lhsLower.contains('y') && !rhsLower.contains('x') && !rhsLower.contains('y')) {
            return null
        }

        // Case 1: y = f(x) or f(x) = ...
        if (lhsLower == "y" || lhsLower == "f(x)" || lhsLower == "g(x)" || lhsLower == "h(x)") {
            if (!rhsLower.contains('y') && isValidExprOfX(rhs)) {
                val prefix = if (lhsLower == "y") "y" else lhsLower
                return ParsedMathEquation.ExplicitY("$prefix $sym ${prettyLabel(rhs)}", rhs, containsTrig(rhs), inequality)
            }
        }
        // Reversed: f(x) = y
        if (rhsLower == "y" && !lhsLower.contains('y') && isValidExprOfX(lhs)) {
            val flipped = flipInequality(inequality)
            return ParsedMathEquation.ExplicitY("y ${flipped.symbol} ${prettyLabel(lhs)}", lhs, containsTrig(lhs), flipped)
        }

        // Case 2: x = constant or x = f(y)
        if (lhsLower == "x" && !rhsLower.contains('x') && isValidExprOfY(rhs)) {
            return ParsedMathEquation.ExplicitX("x $sym ${prettyLabel(rhs)}", rhs, inequality)
        }
        if (rhsLower == "x" && !lhsLower.contains('x') && isValidExprOfY(lhs)) {
            val flipped = flipInequality(inequality)
            return ParsedMathEquation.ExplicitX("x ${flipped.symbol} ${prettyLabel(lhs)}", lhs, flipped)
        }

        // Case 3: Linear in y → solve explicitly `a*x + b*y + c = 0` → `y = (-a*x - c) / b`
        if (isValidExprOfXY(lhs) && isValidExprOfXY(rhs)) {
            val f00 = eval(lhs, 0.0, 0.0) - eval(rhs, 0.0, 0.0)
            val f10 = eval(lhs, 1.0, 0.0) - eval(rhs, 1.0, 0.0)
            val f01 = eval(lhs, 0.0, 1.0) - eval(rhs, 0.0, 1.0)
            val f23 = eval(lhs, 2.0, 3.0) - eval(rhs, 2.0, 3.0)
            val fneg = eval(lhs, -2.0, 2.0) - eval(rhs, -2.0, 2.0)
            if (f00.isFinite() && f10.isFinite() && f01.isFinite() && f23.isFinite() && fneg.isFinite()) {
                val a = f10 - f00
                val b = f01 - f00
                val c = f00
                val isLinear = isClearlyAffineExpression(lhs) && isClearlyAffineExpression(rhs) &&
                    abs((a * 2 + b * 3 + c) - f23) < 1e-6 &&
                    abs((a * -2 + b * 2 + c) - fneg) < 1e-6
                if (isLinear && abs(b) > 1e-9) {
                    val expr = "((${-a})*x + (${-c})) / ($b)"
                    val solvedIneq = if (b < 0.0) flipInequality(inequality) else inequality
                    return ParsedMathEquation.ExplicitY("${prettyLabel(lhs)} $sym ${prettyLabel(rhs)}", expr, false, solvedIneq)
                }
                if (isLinear && abs(a) > 1e-9) {
                    val xVal = -c / a
                    val solvedIneq = if (a < 0.0) flipInequality(inequality) else inequality
                    return ParsedMathEquation.ExplicitX("${prettyLabel(lhs)} $sym ${prettyLabel(rhs)}", xVal.toString(), solvedIneq)
                }
            }
            // Case 4: General implicit curve F(x, y) = 0 (circle, ellipse, hyperbola, etc.)
            val rHint = estimateImplicitSpan(lhs, rhs)
            return ParsedMathEquation.ImplicitXY("${prettyLabel(lhs)} $sym ${prettyLabel(rhs)}", lhs, rhs, rHint, inequality)
        }
        return null
    }

    private fun estimateImplicitSpan(lhs: String, rhs: String): Double {
        // Probe axes for sign changes up to radius 40 so circles like x^2+y^2=25 auto-frame nicely!
        var maxRoot = 5.0
        for (axisX in listOf(true, false)) {
            var prev = Double.NaN
            for (k in -40..40) {
                val t = k.toDouble()
                val v = if (axisX) eval(lhs, t, 0.0) - eval(rhs, t, 0.0) else eval(lhs, 0.0, t) - eval(rhs, 0.0, t)
                if (v.isFinite() && abs(v) < 1e-6) {
                    maxRoot = max(maxRoot, abs(t))
                } else if (prev.isFinite() && v.isFinite() && prev * v < 0.0) {
                    maxRoot = max(maxRoot, abs(t))
                }
                prev = v
            }
        }
        return (maxRoot * 1.45).coerceIn(5.0, 30.0)
    }

    private fun containsTrig(expr: String): Boolean =
        Regex("""\b(sin|cos|tan|csc|sec|cot)\b""", RegexOption.IGNORE_CASE).containsMatchIn(expr)

    private fun isValidExprOfX(expr: String): Boolean {
        val samples = doubleArrayOf(-2.5, -1.0, 0.5, 1.0, 2.0, 3.5)
        return samples.any { eval(expr, x = it, y = 0.0).isFinite() }
    }

    private fun isValidExprOfY(expr: String): Boolean {
        val samples = doubleArrayOf(-2.5, -1.0, 0.5, 1.0, 2.0, 3.5)
        return samples.any { eval(expr, x = 0.0, y = it).isFinite() }
    }

    private fun isValidExprOfXY(expr: String): Boolean {
        val pairs = arrayOf(0.0 to 0.0, 1.0 to 1.0, 2.0 to -1.5, -1.0 to 2.5)
        return pairs.any { (x, y) -> eval(expr, x, y).isFinite() }
    }

    private fun prettyLabel(raw: String): String = raw
        .replace(Regex("""\s+"""), " ")
        .replace("^2", "²")
        .replace("^3", "³")
        .replace("pi", "π")
        .replace("*", "")
        .trim()

    /** Finds approximate x-intercepts (roots) of explicit `y = f(x)` inside `[xMin, xMax]`. */
    fun findRoots(expr: String, xMin: Double, xMax: Double, steps: Int = 400): List<Double> {
        val roots = mutableListOf<Double>()
        val dx = (xMax - xMin) / steps
        var prevX = xMin
        var prevY = eval(expr, prevX)
        for (i in 1..steps) {
            val curX = xMin + i * dx
            val curY = eval(expr, curX)
            if (prevY.isFinite() && curY.isFinite()) {
                if (abs(curY) < 1e-6) {
                    addUnique(roots, curX)
                } else if (prevY * curY < 0.0 && abs(curY - prevY) < 40.0) {
                    // Bisection refinement
                    var lo = prevX
                    var hi = curX
                    var fLo = prevY
                    repeat(20) {
                        val mid = 0.5 * (lo + hi)
                        val fMid = eval(expr, mid)
                        if (!fMid.isFinite()) return@repeat
                        if (fLo * fMid <= 0.0) {
                            hi = mid
                        } else {
                            lo = mid; fLo = fMid
                        }
                    }
                    val r = 0.5 * (lo + hi)
                    if (abs(eval(expr, r)) < 0.1) addUnique(roots, r)
                }
            }
            prevX = curX
            prevY = curY
        }
        return roots.take(6)
    }

    /** Finds approximate intersection points `(x, y)` of two explicit `y = f(x)` curves. */
    fun findIntersections(expr1: String, expr2: String, xMin: Double, xMax: Double): List<Pair<Double, Double>> {
        val diff = "($expr1) - ($expr2)"
        // Identical curves have infinitely many intersections, not a handful of sample points.
        val probes = (0..8).map { xMin + (xMax - xMin) * it / 8.0 }
        if (probes.all { x -> eval(diff, x).let { it.isFinite() && abs(it) < 1e-10 } }) return emptyList()
        return findRoots(diff, xMin, xMax, 400).mapNotNull { rx ->
            val ry = eval(expr1, rx)
            if (ry.isFinite()) snapNearInt(rx) to snapNearInt(ry) else null
        }.take(4)
    }

    /** Finds approximate local vertex / extremum `(x, y)` inside `[xMin, xMax]`. */
    fun findExtrema(expr: String, xMin: Double, xMax: Double, steps: Int = 360): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        val dx = (xMax - xMin) / steps
        var y0 = eval(expr, xMin)
        var y1 = eval(expr, xMin + dx)
        for (i in 2..steps) {
            val x1 = xMin + (i - 1) * dx
            val y2 = eval(expr, xMin + i * dx)
            if (y0.isFinite() && y1.isFinite() && y2.isFinite()) {
                val isMin = y1 < y0 && y1 < y2
                val isMax = y1 > y0 && y1 > y2
                if ((isMin || isMax) && abs(y2 - y0) < 20.0) {
                    // Parabolic interpolation refinement
                    val denom = (y0 - 2 * y1 + y2)
                    val vx = if (abs(denom) > 1e-12) x1 + 0.5 * dx * (y0 - y2) / denom else x1
                    val vy = eval(expr, vx)
                    if (vy.isFinite() && out.none { hypot(it.first - vx, it.second - vy) < dx * 4 }) {
                        out.add(snapNearInt(vx) to snapNearInt(vy))
                    }
                }
            }
            y0 = y1
            y1 = y2
        }
        return out.take(3)
    }

    private fun addUnique(list: MutableList<Double>, v: Double) {
        val snapped = snapNearInt(v)
        if (list.none { abs(it - snapped) < 0.05 }) list.add(snapped)
    }

    internal fun snapNearInt(v: Double): Double {
        val r = v.roundToInt().toDouble()
        return if (abs(v - r) < 1e-3) (if (r == -0.0) 0.0 else r) else v
    }

    internal fun formatNumber(v: Double): String {
        val clean = snapNearInt(v)
        if (abs(clean) < 1e-6) return "0"
        val r = clean.roundToInt()
        if (abs(clean - r) < 1e-3) return r.toString()
        val oneDec = String.format(Locale.US, "%.1f", clean)
        if (abs(clean - oneDec.toDouble()) < 0.02) return oneDec.trimEnd('0').trimEnd('.')
        return String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
    }

    // ---- Tokenizer & Recursive-Descent Parser ----
    private sealed class Tok {
        data class Num(val v: Double) : Tok()
        data class Ident(val s: String) : Tok()
        data class Op(val c: Char) : Tok()
        object LParen : Tok()
        object RParen : Tok()
    }

    private val funcNames = setOf(
        "sin", "cos", "tan", "csc", "sec", "cot",
        "asin", "acos", "atan", "sinh", "cosh", "tanh",
        "sqrt", "cbrt", "abs", "log", "ln", "exp", "floor", "ceil"
    )

    private fun tokenize(s: String): List<Tok>? {
        val raw = mutableListOf<Tok>()
        var i = 0
        val n = s.length
        while (i < n) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    var dots = if (c == '.') 1 else 0
                    i++
                    while (i < n && (s[i].isDigit() || s[i] == '.')) {
                        if (s[i] == '.') dots++
                        i++
                    }
                    if (dots > 1) return null
                    val num = s.substring(start, i).toDoubleOrNull() ?: return null
                    raw.add(Tok.Num(num))
                }
                c.isLetter() -> {
                    val start = i
                    i++
                    while (i < n && s[i].isLetter()) i++
                    val word = s.substring(start, i).lowercase(Locale.US)
                    when {
                        word in funcNames || word == "pi" || word == "e" || word == "x" || word == "y" ->
                            raw.add(Tok.Ident(word))
                        // Handle shorthand like "sinx" → sin(x) or "xy" → x * y
                        funcNames.any { word.startsWith(it) && (word.removePrefix(it) == "x" || word.removePrefix(it) == "y") } -> {
                            val fn = funcNames.first { word.startsWith(it) }
                            val v = word.removePrefix(fn)
                            raw.add(Tok.Ident(fn))
                            raw.add(Tok.LParen)
                            raw.add(Tok.Ident(v))
                            raw.add(Tok.RParen)
                        }
                        word.all { it == 'x' || it == 'y' } -> {
                            word.forEach { ch -> raw.add(Tok.Ident(ch.toString())) }
                        }
                        else -> return null
                    }
                }
                c == '(' -> { raw.add(Tok.LParen); i++ }
                c == ')' -> { raw.add(Tok.RParen); i++ }
                c in "+-*/^" -> { raw.add(Tok.Op(c)); i++ }
                else -> return null
            }
        }
        // Insert implicit '*' (e.g. 2x, 2(x+1), (x-1)(x+2), x sin(x), xy)
        val out = mutableListOf<Tok>()
        for (tok in raw) {
            val prev = out.lastOrNull()
            if (prev != null && needsImplicitMul(prev, tok)) {
                out.add(Tok.Op('*'))
            }
            out.add(tok)
        }
        return out
    }

    private fun needsImplicitMul(prev: Tok, cur: Tok): Boolean {
        val prevIsVal = prev is Tok.Num || prev is Tok.RParen ||
            (prev is Tok.Ident && prev.s !in funcNames)
        val curStartsVal = cur is Tok.Num || cur is Tok.LParen || cur is Tok.Ident
        return prevIsVal && curStartsVal
    }

    private class Parser(
        private val tokens: List<Tok>,
        private val x: Double,
        private val y: Double
    ) {
        var pos = 0

        fun parseExpression(): Double {
            var left = parseTerm()
            while (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Tok.Op && (t.c == '+' || t.c == '-')) {
                    pos++
                    val right = parseTerm()
                    left = if (t.c == '+') left + right else left - right
                } else break
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Tok.Op && (t.c == '*' || t.c == '/')) {
                    pos++
                    val right = parseUnary()
                    left = if (t.c == '*') left * right else {
                        if (abs(right) < 1e-12) Double.NaN else left / right
                    }
                } else break
            }
            return left
        }

        private fun parseUnary(): Double {
            if (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Tok.Op && t.c == '+') { pos++; return parseUnary() }
                if (t is Tok.Op && t.c == '-') { pos++; return -parseUnary() }
            }
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePrimary()
            if (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Tok.Op && t.c == '^') {
                    pos++
                    val exponent = parseUnary()
                    return base.pow(exponent)
                }
            }
            return base
        }

        private fun parsePrimary(): Double {
            if (pos >= tokens.size) return Double.NaN
            return when (val t = tokens[pos++]) {
                is Tok.Num -> t.v
                is Tok.LParen -> {
                    val v = parseExpression()
                    if (pos < tokens.size && tokens[pos] is Tok.RParen) {
                        pos++
                        v
                    } else Double.NaN
                }
                is Tok.Ident -> when (t.s) {
                    "x" -> x
                    "y" -> y
                    "pi" -> PI
                    "e" -> Math.E
                    else -> {
                        if (t.s !in funcNames) return Double.NaN
                        val arg = if (pos < tokens.size && tokens[pos] is Tok.LParen) {
                            pos++
                            val inner = parseExpression()
                            if (pos < tokens.size && tokens[pos] is Tok.RParen) pos++ else return Double.NaN
                            inner
                        } else {
                            parsePrimary()
                        }
                        applyFunc(t.s, arg)
                    }
                }
                else -> Double.NaN
            }
        }

        private fun applyFunc(fn: String, a: Double): Double {
            if (!a.isFinite()) return Double.NaN
            return when (fn) {
                "sin" -> sin(a)
                "cos" -> cos(a)
                "tan" -> if (abs(cos(a)) < 1e-6) Double.NaN else tan(a)
                "csc" -> if (abs(sin(a)) < 1e-6) Double.NaN else 1.0 / sin(a)
                "sec" -> if (abs(cos(a)) < 1e-6) Double.NaN else 1.0 / cos(a)
                "cot" -> if (abs(sin(a)) < 1e-6) Double.NaN else cos(a) / sin(a)
                "asin" -> if (a in -1.0..1.0) asin(a) else Double.NaN
                "acos" -> if (a in -1.0..1.0) acos(a) else Double.NaN
                "atan" -> atan(a)
                "sinh" -> sinh(a)
                "cosh" -> cosh(a)
                "tanh" -> tanh(a)
                "sqrt" -> if (a >= 0.0) sqrt(a) else Double.NaN
                "cbrt" -> cbrt(a)
                "abs" -> abs(a)
                "log" -> if (a > 0.0) log10(a) else Double.NaN
                "ln" -> if (a > 0.0) ln(a) else Double.NaN
                "exp" -> exp(a)
                "floor" -> floor(a)
                "ceil" -> ceil(a)
                else -> Double.NaN
            }
        }
    }
}

// =================================================================================================
// PURE KOTLIN PHYSICS OPTICS RAY DIAGRAM SPEC PARSER (100% JVM unit-testable)
// =================================================================================================

internal enum class OpticsElementType {
    CONCAVE_MIRROR,
    CONVEX_MIRROR,
    CONVEX_LENS,
    CONCAVE_LENS,
    GLASS_PRISM,
    GLASS_SLAB
}

internal enum class OpticsObjectPosition {
    AT_INFINITY,
    BEYOND_C,
    AT_C,
    BETWEEN_C_AND_F,
    AT_F,
    BETWEEN_F_AND_P
}

internal data class OpticsRaySpec(
    val element: OpticsElementType,
    val position: OpticsObjectPosition,
    val title: String,
    val objectDistUnits: Double, // In units of |f| (negative per New Cartesian sign convention)
    val focalLengthUnits: Double, // -1.0 for concave mirror/lens, +1.0 for convex mirror/lens
    val imageDistUnits: Double?, // null if at infinity
    val magnification: Double?,  // null if at infinity
    val imagePositionText: String,
    val imageNatureText: String,
    val imageSizeText: String
)

internal object OpticsRaySpecParser {

    fun parse(rawPrompt: String): OpticsRaySpec? {
        val clean = rawPrompt.trim()
        val mentionsRayOrDiagram = Regex(
            """\b(ray\s+diagram|ray|diagram|image|draw|banao|bana\s*do|generate|create|make|chitra|aarekh|refraction|dispersion|reflection)\b|किरण\s*आरेख|रे\s*डायग्राम|चित्र|आरेख|बनाओ""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean)
        if (!mentionsRayOrDiagram) return null

        val hasPrism = Regex("""\b(prism|dispersion\s+of\s+light|vibgyor)\b|प्रिज्म""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasSlab = Regex("""\b(glass\s+slab|lateral\s+(shift|displacement))\b|कांच\s*का\s*स्लैब|काँच\s*की\s*पट्टी""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasMirror = Regex("""\b(mirror|darpan)\b|दर्पण""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasLens = Regex("""\b(lens|biconvex|biconcave)\b|लेंस""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasConcave = Regex("""\b(concave|biconcave|avtal|avatl|converging\s+mirror|diverging\s+lens)\b|अवतल""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasConvex = Regex("""\b(convex|biconvex|uttal|diverging\s+mirror|converging\s+lens)\b|उत्तल""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val genericRay = Regex("""\b(ray\s+diagram)\b|किरण\s*आरेख|रे\s*डायग्राम""", RegexOption.IGNORE_CASE).containsMatchIn(clean)

        val element = when {
            hasPrism -> OpticsElementType.GLASS_PRISM
            hasSlab -> OpticsElementType.GLASS_SLAB
            hasLens && hasConcave -> OpticsElementType.CONCAVE_LENS
            hasLens && hasConvex -> OpticsElementType.CONVEX_LENS
            hasLens -> OpticsElementType.CONVEX_LENS
            hasMirror && hasConvex -> OpticsElementType.CONVEX_MIRROR
            hasMirror && hasConcave -> OpticsElementType.CONCAVE_MIRROR
            hasMirror -> OpticsElementType.CONCAVE_MIRROR
            genericRay && hasConvex -> OpticsElementType.CONVEX_LENS
            genericRay -> OpticsElementType.CONCAVE_MIRROR
            else -> return null
        }

        if (element == OpticsElementType.GLASS_PRISM) {
            return OpticsRaySpec(
                element = element,
                position = OpticsObjectPosition.BEYOND_C,
                title = "Dispersion of White Light by Glass Prism",
                objectDistUnits = -2.0,
                focalLengthUnits = 1.0,
                imageDistUnits = null,
                magnification = null,
                imagePositionText = "Screen on opposite side",
                imageNatureText = "VIBGYOR Spectrum (7 colours)",
                imageSizeText = "Violet bends most, Red bends least"
            )
        }
        if (element == OpticsElementType.GLASS_SLAB) {
            return OpticsRaySpec(
                element = element,
                position = OpticsObjectPosition.BEYOND_C,
                title = "Refraction Through Rectangular Glass Slab",
                objectDistUnits = -2.0,
                focalLengthUnits = 1.0,
                imageDistUnits = null,
                magnification = null,
                imagePositionText = "Emergent ray parallel to incident ray",
                imageNatureText = "∠i = ∠e, ∠r < ∠i (denser medium)",
                imageSizeText = "Laterally shifted by distance d"
            )
        }

        val pos = detectPosition(clean)
        return buildMirrorOrLensSpec(element, pos)
    }

    private fun detectPosition(s: String): OpticsObjectPosition = when {
        Regex("""\b(infinity|infinite|anant|very\s+far|parallel\s+rays)\b|अनंत""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.AT_INFINITY
        Regex("""\b(between\s+(f|focus|f1)\s+(and|&|aur)\s+(p|pole|o|optical|mirror|lens)|between\s+(p|pole|o)\s+(and|&|aur)\s+(f|focus|f1)|(f|focus|f1)\s+(aur|and|&)\s+(p|pole|o)\s+ke\s+beech|within\s+focal|inside\s+focus)\b|फोकस\s*और\s*(ध्रुव|प्रकाशिक)""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.BETWEEN_F_AND_P
        Regex("""\b(between\s+(c|2f|2f1)\s+(and|&|aur)\s+(f|focus|f1)|between\s+(f|focus|f1)\s+(and|&|aur)\s+(c|2f|2f1)|(c|2f|f|f1)\s+(aur|and|&)\s+(f|c|2f|2f1)\s+ke\s+beech)\b|(F|फोकस)\s*और\s*(C|2F|वक्रता)""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.BETWEEN_C_AND_F
        Regex("""\b(beyond\s+(c|2f|2f1|centre|center)|(c|2f|2f1)\s+se\s+(peeche|piche|door|dur|pare))\b|(C|2F)\s*से\s*(परे|पीछे|दूर)""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.BEYOND_C
        Regex("""\b(at\s+(2f|2f1|c|centre\s+of\s+curvature|center\s+of\s+curvature)|(c|2f|2f1)\s+par)\b|(C|2F|वक्रता\s*केंद्र)\s*पर""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.AT_C
        Regex("""\b(at\s+(f|f1|focus|principal\s+focus)|(f|f1|focus)\s+par)\b|(F|फोकस)\s*पर""", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            OpticsObjectPosition.AT_F
        else -> OpticsObjectPosition.BEYOND_C
    }

    private fun buildMirrorOrLensSpec(element: OpticsElementType, pos: OpticsObjectPosition): OpticsRaySpec {
        val isMirror = element == OpticsElementType.CONCAVE_MIRROR || element == OpticsElementType.CONVEX_MIRROR
        val f = when (element) {
            OpticsElementType.CONCAVE_MIRROR -> -1.0
            OpticsElementType.CONVEX_MIRROR -> +1.0
            OpticsElementType.CONVEX_LENS -> +1.0
            OpticsElementType.CONCAVE_LENS -> -1.0
            else -> 1.0
        }
        val u = when (pos) {
            OpticsObjectPosition.AT_INFINITY -> -100.0
            OpticsObjectPosition.BEYOND_C -> -2.75
            OpticsObjectPosition.AT_C -> -2.0
            OpticsObjectPosition.BETWEEN_C_AND_F -> -1.48
            OpticsObjectPosition.AT_F -> -1.0
            OpticsObjectPosition.BETWEEN_F_AND_P -> -0.58
        }

        // Exact New Cartesian mirror formula (1/v = 1/f - 1/u) & thin lens formula (1/v = 1/f + 1/u)
        val invV = if (isMirror) (1.0 / f) - (1.0 / u) else (1.0 / f) + (1.0 / u)
        val atInf = abs(invV) < 1e-4
        val v = if (atInf) null else (1.0 / invV)
        val m = when {
            pos == OpticsObjectPosition.AT_INFINITY -> 0.0
            v == null -> null
            isMirror -> -v / u
            else -> v / u
        }

        val elemName = when (element) {
            OpticsElementType.CONCAVE_MIRROR -> "Concave Mirror"
            OpticsElementType.CONVEX_MIRROR -> "Convex Mirror"
            OpticsElementType.CONVEX_LENS -> "Convex Lens"
            OpticsElementType.CONCAVE_LENS -> "Concave Lens"
            else -> ""
        }
        val posLabel = when (pos) {
            OpticsObjectPosition.AT_INFINITY -> "Object at Infinity"
            OpticsObjectPosition.BEYOND_C -> if (isMirror) "Object Beyond C" else "Object Beyond 2F₁"
            OpticsObjectPosition.AT_C -> if (isMirror) "Object at C" else "Object at 2F₁"
            OpticsObjectPosition.BETWEEN_C_AND_F -> if (isMirror) "Object Between C & F" else "Object Between 2F₁ & F₁"
            OpticsObjectPosition.AT_F -> if (isMirror) "Object at F" else "Object at F₁"
            OpticsObjectPosition.BETWEEN_F_AND_P -> if (isMirror) "Object Between F & P" else "Object Between F₁ & O"
        }

        val (imgPos, nature, size) = when (element) {
            OpticsElementType.CONCAVE_MIRROR -> when (pos) {
                OpticsObjectPosition.AT_INFINITY -> Triple("At Focus (F)", "Real & Inverted", "Point-sized")
                OpticsObjectPosition.BEYOND_C -> Triple("Between F & C", "Real & Inverted", "Diminished")
                OpticsObjectPosition.AT_C -> Triple("At C", "Real & Inverted", "Same size")
                OpticsObjectPosition.BETWEEN_C_AND_F -> Triple("Beyond C", "Real & Inverted", "Magnified")
                OpticsObjectPosition.AT_F -> Triple("At Infinity", "Real & Inverted", "Highly enlarged")
                OpticsObjectPosition.BETWEEN_F_AND_P -> Triple("Behind the mirror", "Virtual & Erect", "Enlarged")
            }
            OpticsElementType.CONVEX_MIRROR -> if (pos == OpticsObjectPosition.AT_INFINITY) {
                Triple("At Focus (F) behind mirror", "Virtual & Erect", "Point-sized")
            } else {
                Triple("Between P & F behind mirror", "Virtual & Erect", "Diminished")
            }
            OpticsElementType.CONVEX_LENS -> when (pos) {
                OpticsObjectPosition.AT_INFINITY -> Triple("At Focus (F₂)", "Real & Inverted", "Point-sized")
                OpticsObjectPosition.BEYOND_C -> Triple("Between F₂ & 2F₂", "Real & Inverted", "Diminished")
                OpticsObjectPosition.AT_C -> Triple("At 2F₂", "Real & Inverted", "Same size")
                OpticsObjectPosition.BETWEEN_C_AND_F -> Triple("Beyond 2F₂", "Real & Inverted", "Magnified")
                OpticsObjectPosition.AT_F -> Triple("At Infinity", "Real & Inverted", "Highly enlarged")
                OpticsObjectPosition.BETWEEN_F_AND_P -> Triple("Same side as object", "Virtual & Erect", "Enlarged")
            }
            OpticsElementType.CONCAVE_LENS -> if (pos == OpticsObjectPosition.AT_INFINITY) {
                Triple("At Focus (F₁)", "Virtual & Erect", "Point-sized")
            } else {
                Triple("Between F₁ & O (same side)", "Virtual & Erect", "Diminished")
            }
            else -> Triple("", "", "")
        }

        val title = if ((element == OpticsElementType.CONVEX_MIRROR || element == OpticsElementType.CONCAVE_LENS) &&
            pos != OpticsObjectPosition.AT_INFINITY
        ) {
            "$elemName Ray Diagram"
        } else {
            "$elemName · $posLabel"
        }

        return OpticsRaySpec(
            element = element,
            position = pos,
            title = title,
            objectDistUnits = u,
            focalLengthUnits = f,
            imageDistUnits = v,
            magnification = m,
            imagePositionText = imgPos,
            imageNatureText = nature,
            imageSizeText = size
        )
    }
}
