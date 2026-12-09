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

# --- Crash fix: keep ALL app code. The app package is small compared to   ---
# --- bundled libraries (ML Kit, pdfbox, icons), so shrinking/obfuscating  ---
# --- it saves little and has repeatedly caused release-only runtime crashes ---
# --- (e.g. ClassNotFoundException / NoSuchMethodException when opening    ---
# --- the AI Tutor screen). Debug builds never minify, which hid the bug.  ---
-keep class com.smartfocusai.app.** { *; }
-keepclassmembers class com.smartfocusai.app.** { *; }

# Generic signatures & annotations relied on by Compose/lifecycle reflection
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,PermittedSubclasses
