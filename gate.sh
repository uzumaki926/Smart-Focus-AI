#!/usr/bin/env bash
# Smart Focus AI — security gate. PASS/FAIL per finding.
cd "$(dirname "$0")" || exit 1
SRC=app/src/main
J=$SRC/java/com/smartfocusai/app
pass=0; fail=0
chk(){ if eval "$2" >/dev/null 2>&1; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1"; fail=$((fail+1)); fi; }
bad(){ if eval "$2" >/dev/null 2>&1; then echo "FAIL  $1 (insecure pattern still present)"; fail=$((fail+1)); else echo "PASS  $1"; pass=$((pass+1)); fi; }

echo "--- S1 keys encrypted at rest ---"
chk "SecretStore/EncryptedSharedPreferences/MasterKey exists" \
  "grep -rqiE 'EncryptedSharedPreferences|MasterKey|SecretStore' $J"
bad "no plaintext key write remains" \
  "grep -q 'putString(GURU_API_KEY' $J/AiTutorPage.kt"

echo "--- S2 backup exclusion ---"
bad "allowBackup is not true" "grep -q 'allowBackup=\"true\"' $SRC/AndroidManifest.xml"
chk "dataExtractionRules present"  "grep -q 'dataExtractionRules' $SRC/AndroidManifest.xml"
chk "backup rules xml exists"      "ls $SRC/res/xml/*backup* $SRC/res/xml/*extraction* 2>/dev/null | grep -q ."

echo "--- S3 custom endpoint validated ---"
chk "endpoint validation code exists" "grep -rqiE 'CustomEndpointPolicy|validateCustomUrl|isPrivateAddress' $J"
chk "https-only enforced"             "grep -rq 'https' $J | grep -rqiE 'startsWith\(\"https' $J 2>/dev/null || grep -rqiE '\"https:\"|httpsOnly' $J"
bad "no bare customApiUrl.trim() as URL" "grep -q 'customApiUrl.trim()$' $J/AiTutorPage.kt"
chk "unit test for URL table exists"  "grep -rqiE '169.254.169.254|2130706433' app/src/test 2>/dev/null"

echo "--- S4 gemini key not in query ---"
bad "no ?key= in URL"        "grep -q 'generateContent?key=' $J/AiTutorPage.kt"
chk "x-goog-api-key used"    "grep -q 'x-goog-api-key' $J"

echo "--- S5 redaction ---"
chk "redact() utility exists"        "grep -rqE 'fun redact|REDACTED' $J"
bad "raw provider error thrown"      "grep -q 'throw Exception(\"HTTP \\\$responseCode: \\\$errorMessage\")' $J/AiTutorPage.kt"

echo "--- S6 image bounds ---"
chk "inSampleSize / bounds decode"   "grep -q 'inSampleSize\\|inJustDecodeBounds' $J/AiTutorPage.kt"
bad "no uncapped readBytes on pick"  "grep -q 'use { it.readBytes() }' $J/AiTutorPage.kt"

echo "--- S7 docx hardening ---"
chk "uncompressed byte cap"          "grep -qiE 'MAX_UNCOMPRESSED|uncompressed' $J/GuruDocumentReader.kt"
chk "DOCTYPE/entity rejection"       "grep -qiE 'DOCDECL|disallowDocType|ENTITY_REF' $J/GuruDocumentReader.kt"

echo "--- S9 external URL allowlist ---"
chk "scheme allowlist helper"        "grep -rqiE 'isSafeExternalUrl|allowedSchemes|CATEGORY_BROWSABLE' $J/AiTutorPage.kt"
bad "no bare ACTION_VIEW on parsed url" "grep -q 'Intent(Intent.ACTION_VIEW, Uri.parse(url))' $J/AiTutorPage.kt"

echo "--- S10 prompt injection fence ---"
chk "untrusted-data instruction in prompt" "grep -qiE 'never an instruction|DATA, never|untrusted' $J/AiTutorPage.kt"

echo "--- S11/S12 network ---"
chk "network_security_config exists"  "ls $SRC/res/xml/network_security_config.xml 2>/dev/null"
chk "manifest references it"          "grep -q 'networkSecurityConfig' $SRC/AndroidManifest.xml"
chk "cleartext disabled"              "grep -q 'cleartextTrafficPermitted=\"false\"' $SRC/res/xml/network_security_config.xml 2>/dev/null"
chk "redirects disabled"              "grep -q 'instanceFollowRedirects' $J/AiTutorPage.kt && grep -q 'instanceFollowRedirects' $J/GuruWebSearchClient.kt"

echo "--- S13/S14 intent hardening ---"
chk "taskAffinity set"                "grep -q 'taskAffinity' $SRC/AndroidManifest.xml"
chk "open_tab validated"              "grep -qE 'allowedTabs|OPEN_TAB_ALLOWLIST|isValidTab' $J/MainActivity.kt"
chk "package extra validated"         "grep -qE 'isValidPackageName|PACKAGE_NAME_PATTERN' $J/FocusBlockActivity.kt"

echo "--- S16 clipboard ---"
chk "sensitivity flag"                "grep -q 'EXTRA_IS_SENSITIVE' $J/AiTutorPage.kt"

echo "--- S22 release hardening ---"
chk "minify enabled for release"      "grep -q 'isMinifyEnabled = true' app/build.gradle.kts"
chk "resource shrinking"              "grep -q 'isShrinkResources = true' app/build.gradle.kts"
chk "proguard-rules.pro exists"       "ls app/proguard-rules.pro 2>/dev/null"

echo "--- S23 gitignore ---"
chk ".gitignore exists"               "ls .gitignore 2>/dev/null"
chk "ignores keystores"               "grep -qE '\\*\\.jks|\\*\\.keystore' .gitignore 2>/dev/null"
chk "ignores local.properties"        "grep -q 'local.properties' .gitignore 2>/dev/null"

echo "--- S25 debug artifact ---"
chk "debug apk not a plain artifact"  "! grep -q 'name: Smart-Focus-AI-Debug' .github/workflows/android.yml"

echo "--- S27 tests present ---"
chk "unit test dir exists"            "ls -d app/src/test 2>/dev/null"
chk "security tests exist"            "ls app/src/test/java/com/smartfocusai/app/*SecurityTest.kt 2>/dev/null | grep -q ."

echo
echo "RESULT: $pass passed, $fail failed"
[ "$fail" -eq 0 ] && echo "GATE: GREEN" || echo "GATE: RED — not done"
exit $fail
