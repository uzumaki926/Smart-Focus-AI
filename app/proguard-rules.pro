# Smart Focus AI — R8 / ProGuard rules

# Preserve pdfbox-android optional references and resource loaders
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn com.tom_roush.harmony.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.xml.**
-dontwarn org.apache.commons.logging.**

# pdfbox-android's JPXFilter references the OPTIONAL JPEG2000 codec
# (com.gemalto.jp2.JP2Decoder/JP2Encoder from the JP2ForAndroid project), which this app does
# not depend on and never calls (JPEG2000 images inside a PDF are not a supported/used path
# here). Without this, R8 fails the release build with "Missing class com.gemalto.jp2.*"
# (a documented pdfbox-android issue, not specific to this app's code).
-dontwarn com.gemalto.jp2.**

# ML Kit bundled on-device text recognition optional references
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.android.odml.**

# Keep Android entry points declared in AndroidManifest.xml
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.accessibilityservice.AccessibilityService

# --- Crash fix: ViewModels are instantiated reflectively via viewModel()/ ---
# --- ViewModelProvider; R8 must never strip their constructors.           ---
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keep class * extends androidx.lifecycle.AndroidViewModel { <init>(...); }
-keep class androidx.lifecycle.** { *; }

# --- Deliberate scope limit: keep ALL app code un-obfuscated/un-stripped. ---
# --- A prior full-minification attempt caused unreproduced release-only  ---
# --- runtime crashes when opening the AI Tutor screen (debug/minify-off  ---
# --- builds never crashed, and no device was available to root-cause it  ---
# --- further). The app package is small next to the bundled libraries    ---
# --- (ML Kit, pdfbox-android, Compose runtime), so R8 shrinking/renaming ---
# --- those dependencies still delivers most of the size/hardening win    ---
# --- without re-risking that crash. Narrowing this keep rule requires a  ---
# --- real device to reproduce and bisect the original crash first.       ---
-keep class com.smartfocusai.app.** { *; }
-keepclassmembers class com.smartfocusai.app.** { *; }

# Generic signatures & annotations relied on by Compose/lifecycle reflection
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,PermittedSubclasses
