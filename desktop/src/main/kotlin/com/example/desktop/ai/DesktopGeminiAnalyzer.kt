package com.example.desktop.ai

import com.example.desktop.data.DesktopDataUsageTracker
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.GoldSpotQuote
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroDriverStatus
import com.example.model.MacroFactor
import com.example.model.NewsArticle
import com.example.model.RawNewsItem
import com.example.model.ScalpingHorizon
import com.example.model.SessionSynthesis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class DesktopArticleAnalysis(
    val id: String,
    val summaryFr: String,
    val bias: DirectionalBias,
    val conviction: Int,
    val economicReasonFr: String,
    val horizon: ScalpingHorizon,
    val macroFactors: List<MacroFactor>,
    val impactScore: Int,
    val isRelevantToXau: Boolean
)

data class DesktopEventAnalysis(
    val bias: DirectionalBias,
    val conviction: Int,
    val summaryFr: String,
    val scenarioFr: String
)

class DesktopGeminiAnalyzer {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addNetworkInterceptor(DesktopDataUsageTracker.networkInterceptor())
        .build()

    private val baseUrl = "https://generativelanguage.googleapis.com/v1beta/models"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val systemPrompt = """
        Tu es un analyste fondamental senior spécialisé EXCLUSIVEMENT sur l'or (XAUUSD).
        Phrases courtes, directes, en français. Heures exclusivement en EAT (heure de Madagascar, UTC+3).
        Ne jamais inventer de chiffres ou de prix absents des textes fournis.
    """.trimIndent()

    private val fallbackModels = listOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.0-flash",
        "gemini-flash-latest"
    )

    @Volatile
    private var cachedModelsKey: String = ""
    @Volatile
    private var cachedModelsAtMs: Long = 0L
    @Volatile
    private var cachedModelsList: List<String> = emptyList()

    private fun discoverModels(apiKey: String): List<String> {
        val now = System.currentTimeMillis()
        if (apiKey == cachedModelsKey && cachedModelsList.isNotEmpty() && now - cachedModelsAtMs < 30 * 60_000L) {
            return cachedModelsList
        }
        return runCatching {
            val req = Request.Builder()
                .url("$baseUrl?pageSize=60")
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return fallbackModels
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("models") ?: return fallbackModels
                val found = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                    var ok = false
                    for (j in 0 until methods.length()) if (methods.optString(j) == "generateContent") ok = true
                    if (!ok) continue
                    val name = obj.optString("name").removePrefix("models/").trim()
                    val lower = name.lowercase(Locale.US)
                    if (lower.startsWith("gemini-") &&
                        listOf("embedding", "imagen", "veo", "tts", "audio", "live", "image", "robotics").none { it in lower }
                    ) {
                        found.add(name)
                    }
                }
                found.sortedBy {
                    val l = it.lowercase(Locale.US)
                    when {
                        "2.5-flash-lite" in l -> 10
                        "flash-lite" in l -> 15
                        "2.5-flash" in l -> 20
                        "flash" in l -> 30
                        "pro" in l -> 50
                        else -> 80
                    }
                }.ifEmpty { fallbackModels }.take(5).also {
                    cachedModelsKey = apiKey
                    cachedModelsAtMs = now
                    cachedModelsList = it
                }
            }
        }.getOrDefault(fallbackModels)
    }

    private suspend fun callGemini(apiKey: String, prompt: String, schema: JSONObject, maxTokens: Int): String =
        withContext(Dispatchers.IO) {
            val key = apiKey.trim()
            require(key.isNotEmpty()) { "Clé API Gemini manquante (saisissez-la dans Réglages → Clé IA)." }

            val models = discoverModels(key)
            var lastErr: Exception? = null

            for (model in models) {
                val payload = JSONObject()
                    .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("responseMimeType", "application/json")
                            .put("responseSchema", schema)
                            .put("maxOutputTokens", maxTokens)
                    )
                    .toString()

                val req = Request.Builder()
                    .url("$baseUrl/$model:generateContent")
                    .header("x-goog-api-key", key)
                    .post(payload.toRequestBody(jsonMedia))
                    .build()

                try {
                    client.newCall(req).execute().use { res ->
                        val body = res.body?.string().orEmpty()
                        if (!res.isSuccessful) {
                            val errMsg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
                            if (res.code == 401 || res.code == 403) {
                                throw IllegalStateException("Clé API Gemini refusée (HTTP ${res.code}).")
                            }
                            lastErr = IllegalStateException("Gemini HTTP ${res.code} sur $model : ${errMsg.take(140)}")
                            return@use
                        }
                        val parts = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")
                            ?: throw IllegalStateException("Réponse Gemini vide.")
                        val sb = StringBuilder()
                        for (i in 0 until parts.length()) {
                            val p = parts.optJSONObject(i) ?: continue
                            if (!p.optBoolean("thought", false)) sb.append(p.optString("text"))
                        }
                        var txt = sb.toString().trim()
                        if (txt.startsWith("```")) {
                            txt = txt.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                        }
                        val firstBrace = txt.indexOf('{')
                        val lastBrace = txt.lastIndexOf('}')
                        if (firstBrace >= 0 && lastBrace > firstBrace) {
                            txt = txt.substring(firstBrace, lastBrace + 1)
                        }
                        return@withContext txt
                    }
                } catch (e: Exception) {
                    lastErr = e
                    if (e.message?.contains("refusée") == true) throw e
                }
            }
            throw lastErr ?: IllegalStateException("Aucun modèle Gemini n'a répondu.")
        }

    suspend fun analyzeBatch(rawItems: List<RawNewsItem>, apiKey: String): List<DesktopArticleAnalysis> {
        if (rawItems.isEmpty()) return emptyList()
        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }
        val prompt = buildString {
            appendLine("Analyse les actualités suivantes pour le scalping XAUUSD. Conserve exactement chaque `id`.")
            rawItems.forEach {
                appendLine("---")
                appendLine("id: ${it.id}")
                appendLine("source: ${it.sourceName} | ${timeFmt.format(Date(it.publishedAtEpochMs))}")
                appendLine("titre: ${it.title}")
                if (it.snippet.isNotBlank()) appendLine("extrait: ${it.snippet}")
            }
        }
        val biasEnum = JSONArray(listOf("HAUSSIER", "BAISSIER", "NEUTRE"))
        val horizonEnum = JSONArray(listOf("TRES_COURT_TERME", "INTRADAY", "COURT_TERME"))
        val factorEnum = JSONArray(listOf("TAUX_DIRECTEURS", "INFLATION", "USD_DXY", "RENDEMENTS_REELS", "GEOPOLITIQUE", "BANQUES_CENTRALES", "DONNEES_ECO"))
        val itemProps = JSONObject()
            .put("id", JSONObject().put("type", "STRING"))
            .put("isRelevantToXau", JSONObject().put("type", "BOOLEAN"))
            .put("summaryFr", JSONObject().put("type", "STRING"))
            .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum))
            .put("conviction", JSONObject().put("type", "INTEGER"))
            .put("economicReasonFr", JSONObject().put("type", "STRING"))
            .put("horizon", JSONObject().put("type", "STRING").put("enum", horizonEnum))
            .put("macroFactors", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING").put("enum", factorEnum)))
            .put("impactScore", JSONObject().put("type", "INTEGER"))
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject().put("analyses", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "OBJECT").put("properties", itemProps))))
            .put("required", JSONArray(listOf("analyses")))

        val json = callGemini(apiKey, prompt, schema, 4096)
        val arr = JSONObject(json).optJSONArray("analyses") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val fArr = o.optJSONArray("macroFactors")
                val factors = buildList {
                    if (fArr != null) for (j in 0 until fArr.length()) MacroFactor.fromRaw(fArr.optString(j))?.let(::add)
                }
                add(
                    DesktopArticleAnalysis(
                        id = o.optString("id"),
                        summaryFr = o.optString("summaryFr").trim(),
                        bias = DirectionalBias.fromRaw(o.optString("bias")),
                        conviction = o.optInt("conviction", 50).coerceIn(0, 100),
                        economicReasonFr = o.optString("economicReasonFr").trim(),
                        horizon = ScalpingHorizon.fromRaw(o.optString("horizon")),
                        macroFactors = factors.distinct(),
                        impactScore = o.optInt("impactScore", 5).coerceIn(1, 10),
                        isRelevantToXau = o.optBoolean("isRelevantToXau", true)
                    )
                )
            }
        }
    }

    suspend fun synthesizeSession(
        articles: List<NewsArticle>,
        upcomingEvents: List<EconomicEvent>,
        goldQuote: GoldSpotQuote?,
        confluence: MacroConfluenceSnapshot?,
        apiKey: String,
        hasRealChange: Boolean = true
    ): SessionSynthesis {
        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }
        val top = articles.filter { it.isAnalyzed }.sortedByDescending { it.impactScore }.take(10)
        val prompt = buildString {
            appendLine("Synthèse XAUUSD (heure Madagascar EAT : ${timeFmt.format(Date())}).")
            goldQuote?.let {
                val pctTag = if (hasRealChange) " (${String.format(Locale.US, "%+.2f%%", it.changePercent)})" else ""
                appendLine("XAUUSD Spot: ${String.format(Locale.US, "%.2f", it.price)} USD$pctTag")
            }
            confluence?.dxy?.let { appendLine("DXY: ${String.format(Locale.US, "%.2f", it.value)} (${String.format(Locale.US, "%+.2f%%", it.changePercent)})") }
            confluence?.us10y?.let { appendLine("US10Y: ${String.format(Locale.US, "%.2f%%", it.value)} (${String.format(Locale.US, "%+.2f%%", it.changePercent)})") }
            appendLine("Règles : écris les prix en USD ou $ (jamais EAT après un prix) ; donne les convictions en pourcentage entier de 0 à 100 (ex: 75 pour 75%, jamais 0 à 10).")
            appendLine("News :")
            top.forEach { appendLine("- [${it.bias.shortFr} ${it.impactScore}/10] ${it.summaryFr}") }
            appendLine("Prochaines annonces :")
            upcomingEvents.take(6).forEach {
                appendLine("- ${timeFmt.format(Date(it.scheduledAtEpochMs))} ${it.country} ${it.title} (Prév ${it.forecast.ifBlank { "N/D" }})")
            }
        }
        val biasEnum = JSONArray(listOf("HAUSSIER", "BAISSIER", "NEUTRE"))
        val factorEnum = JSONArray(listOf("TAUX_DIRECTEURS", "INFLATION", "USD_DXY", "RENDEMENTS_REELS", "GEOPOLITIQUE", "BANQUES_CENTRALES", "DONNEES_ECO"))
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("globalBias", JSONObject().put("type", "STRING").put("enum", biasEnum))
                    .put("globalConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier entre 0 et 100 (ex: 75 pour 75%, jamais 0 à 10)"))
                    .put("scalpingBias", JSONObject().put("type", "STRING").put("enum", biasEnum))
                    .put("scalpingConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier entre 0 et 100 (ex: 70 pour 70%, jamais 0 à 10)"))
                    .put("scalpingBriefFr", JSONObject().put("type", "STRING"))
                    .put("intradayBias", JSONObject().put("type", "STRING").put("enum", biasEnum))
                    .put("intradayConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier entre 0 et 100 (ex: 70 pour 70%, jamais 0 à 10)"))
                    .put("intradayBriefFr", JSONObject().put("type", "STRING"))
                    .put("sessionHeadlineFr", JSONObject().put("type", "STRING"))
                    .put("sessionBriefFr", JSONObject().put("type", "STRING"))
                    .put("scalpingRiskAlertFr", JSONObject().put("type", "STRING"))
                    .put(
                        "drivers",
                        JSONObject().put("type", "ARRAY").put(
                            "items",
                            JSONObject().put("type", "OBJECT").put(
                                "properties",
                                JSONObject()
                                    .put("factor", JSONObject().put("type", "STRING").put("enum", factorEnum))
                                    .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum))
                                    .put("noteFr", JSONObject().put("type", "STRING"))
                            )
                        )
                    )
            )
            .put("required", JSONArray(listOf("globalBias", "globalConviction", "sessionHeadlineFr", "sessionBriefFr")))

        val json = callGemini(apiKey, prompt, schema, 2048)
        val root = JSONObject(json)
        val gBias = DirectionalBias.fromRaw(root.optString("globalBias"))
        val gConv = normalizeConviction(root.optInt("globalConviction", 50))
        val dArr = root.optJSONArray("drivers")
        val drivers = buildList {
            if (dArr != null) for (i in 0 until dArr.length()) {
                val o = dArr.optJSONObject(i) ?: continue
                val f = MacroFactor.fromRaw(o.optString("factor")) ?: continue
                add(MacroDriverStatus(f, DirectionalBias.fromRaw(o.optString("bias")), o.optString("noteFr").trim()))
            }
        }
        return SessionSynthesis(
            globalBias = gBias,
            globalConviction = gConv,
            sessionHeadlineFr = root.optString("sessionHeadlineFr").trim(),
            sessionBriefFr = root.optString("sessionBriefFr").trim(),
            drivers = drivers,
            scalpingRiskAlertFr = root.optString("scalpingRiskAlertFr").trim(),
            generatedAtEpochMs = System.currentTimeMillis(),
            analyzedArticleCount = top.size,
            sourceHash = "${top.size}_${System.currentTimeMillis() / 60_000L}",
            scalpingBias = DirectionalBias.fromRaw(root.optString("scalpingBias").ifBlank { gBias.name }),
            scalpingConviction = normalizeConviction(root.optInt("scalpingConviction", gConv)),
            scalpingBriefFr = root.optString("scalpingBriefFr").trim(),
            intradayBias = DirectionalBias.fromRaw(root.optString("intradayBias").ifBlank { gBias.name }),
            intradayConviction = normalizeConviction(root.optInt("intradayConviction", gConv)),
            intradayBriefFr = root.optString("intradayBriefFr").trim()
        )
    }

    private fun normalizeConviction(raw: Int): Int {
        val clamped = raw.coerceIn(0, 100)
        return if (clamped in 1..10) clamped * 10 else clamped
    }

    suspend fun analyzeEventScenario(
        event: EconomicEvent,
        goldQuote: GoldSpotQuote?,
        confluence: MacroConfluenceSnapshot?,
        apiKey: String,
        hasRealChange: Boolean = true
    ): DesktopEventAnalysis {
        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }
        val prompt = buildString {
            appendLine("Analyse cet événement macro pour XAUUSD (heure Madagascar EAT).")
            appendLine("Événement : ${event.country} — ${event.title} (impact ${event.impact.labelFr})")
            appendLine("Date : ${timeFmt.format(Date(event.scheduledAtEpochMs))}")
            appendLine("Actuel : ${event.actual.ifBlank { "Non publié" }} | Prév : ${event.forecast.ifBlank { "N/D" }} | Préc : ${event.previous.ifBlank { "N/D" }}")
            if (event.revisedPrevious.isNotBlank()) appendLine("Révisé : ${event.revisedPrevious}")
            if (event.description.isNotBlank()) appendLine("Contexte : ${event.description.take(280)}")
            goldQuote?.let {
                val pctTag = if (hasRealChange) " (${String.format(Locale.US, "%+.2f%%", it.changePercent)})" else ""
                appendLine("Spot actuel : ${String.format(Locale.US, "%.2f", it.price)}$pctTag")
            }
            confluence?.dxy?.let { appendLine("DXY : ${String.format(Locale.US, "%.2f", it.value)} (${String.format(Locale.US, "%+.2f%%", it.changePercent)})") }
            appendLine("Donne un biais XAUUSD court et deux scénarios concrets (au-dessus / sous la prévision, ou interprétation du chiffre publié).")
        }
        val biasEnum = JSONArray(listOf("HAUSSIER", "BAISSIER", "NEUTRE"))
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum))
                    .put("conviction", JSONObject().put("type", "INTEGER"))
                    .put("summaryFr", JSONObject().put("type", "STRING"))
                    .put("scenarioFr", JSONObject().put("type", "STRING"))
            )
            .put("required", JSONArray(listOf("bias", "conviction", "summaryFr", "scenarioFr")))

        val json = callGemini(apiKey, prompt, schema, 1024)
        val root = JSONObject(json)
        return DesktopEventAnalysis(
            bias = DirectionalBias.fromRaw(root.optString("bias")),
            conviction = root.optInt("conviction", 50).coerceIn(0, 100),
            summaryFr = root.optString("summaryFr").trim(),
            scenarioFr = root.optString("scenarioFr").trim()
        )
    }
}
