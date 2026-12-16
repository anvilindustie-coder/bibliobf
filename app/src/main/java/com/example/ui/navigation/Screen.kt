package com.example.ui.navigation

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Welcome : Screen("welcome")
    object ProfileSetup : Screen("profile_setup")
    object Auth : Screen("auth?isSignUp={isSignUp}") {
        fun createRoute(isSignUp: Boolean = false) = "auth?isSignUp=$isSignUp"
    }

    object Home : Screen("home")
    object Search : Screen("search?query={query}&grade={grade}&subject={subject}&docType={docType}&category={category}") {
        fun createRoute(
            query: String? = null,
            grade: String? = null,
            subject: String? = null,
            docType: String? = null,
            category: String? = null
        ): String {
            val q = query ?: ""
            val g = grade ?: ""
            val s = subject ?: ""
            val d = docType ?: ""
            val c = category ?: ""
            return "search?query=$q&grade=$g&subject=$s&docType=$d&category=$c"
        }
    }
    object Upload : Screen("upload?isRoman={isRoman}&scanMode={scanMode}") {
        fun createRoute(isRoman: Boolean = false, scanMode: Boolean = false): String =
            "upload?isRoman=$isRoman&scanMode=$scanMode"
    }
    object Library : Screen("library")
    object Learn : Screen("learn")
    object Profile : Screen("profile")
    object Settings : Screen("settings")
    object About : Screen("about")
    
    object DocumentDetail : Screen("document_detail/{docId}") {
        fun createRoute(docId: String) = "document_detail/${android.net.Uri.encode(docId)}"
    }
    
    object PdfReader : Screen("pdf_reader/{docId}?page={page}&correction={correction}") {
        fun createRoute(docId: String, page: Int = 1, correctionIndex: Int = -1) =
            "pdf_reader/${android.net.Uri.encode(docId)}?page=$page&correction=$correctionIndex"
    }
    
    object AiAssistant : Screen("ai_assistant?docId={docId}&question={question}") {
        fun createRoute(docId: String? = null, question: String? = null): String {
            val cleanDocId = docId?.trim()?.takeIf { it.isNotBlank() }
            val cleanQ = question
                ?.replace(Regex("[\\r\\n]+"), " ")
                ?.trim()
                ?.take(400)
                ?.takeIf { it.isNotBlank() }
            val docParam = cleanDocId?.let { android.net.Uri.encode(it) } ?: ""
            val qParam = cleanQ?.let { android.net.Uri.encode(it) } ?: ""
            return "ai_assistant?docId=$docParam&question=$qParam"
        }
    }
    
    object Notifications : Screen("notifications")
    object Novels : Screen("novels?genre={genre}") {
        fun createRoute(genre: String? = null): String {
            val g = genre ?: ""
            return "novels?genre=$g"
        }
    }
    
    // Admin screens
    object AdminDashboard : Screen("admin_dashboard")
    object AdminMassImport : Screen("admin_mass_import")
    object AdminReports : Screen("admin_reports")
    object AdminDocsToVerify : Screen("admin_docs_to_verify")
}
