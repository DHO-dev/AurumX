package com.example.ai

import android.util.Log
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.MacroDriverStatus
import com.example.model.MacroFactor
import com.example.model.NewsArticle
import com.example.model.RawNewsItem
import com.example.model.ScalpingHorizon
import com.example.model.SessionSynthesis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "XauFundamentalAnalyzer"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

class GeminiMissingKeyException : IllegalStateException(
    "Clé API Gemini manquante : saisissez votre clé dans l'onglet Sources pour activer l'analyse IA."
)

class GeminiApiException(
    val httpCode: Int?,
    override val message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

data class AnalyzedArticleOutput(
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

private data class ModelAttempt(
    val modelName: String,
    val thinkingLevel: String?,
    val timeoutMs: Long
)

class XauFundamentalAnalyzer {

    private val primaryHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fallbackHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val modelChain = listOf(
        ModelAttempt(modelName = "gemini-4-hydrogen", thinkingLevel = "LOW", timeoutMs = 25_000L),
        ModelAttempt(modelName = "gemini-3.8-flash", thinkingLevel = "LOW", timeoutMs = 30_000L),
        ModelAttempt(modelName = "gemini-3.5-flash-lite", thinkingLevel = "MINIMAL", timeoutMs = 30_000L),
        ModelAttempt(modelName = "gemini-3.5-flash-lite", thinkingLevel = null, timeoutMs = 35_000L)
    )

    private val systemPromptText = """
        Tu es un analyste fondamental senior spécialisé EXCLUSIVEMENT sur l'or (XAUUSD) pour le trading en scalping (style PolairyX).
        Règles strictes :
        1. Périmètre : uniquement l'impact sur XAUUSD. Ignore toute autre classe d'actifs sauf comme catalyseur de l'or (DXY, rendements US 10Y, Fed, inflation, géopolitique).
        2. Mécanismes économiques exacts :
           - Taux directeurs plus restrictifs (hawkish) / hausse des rendements réels US / USD fort -> généralement BAISSIER sur XAUUSD.
           - Taux plus accommodants (dovish) / baisse des rendements réels / emploi faible / ralentissement US -> généralement HAUSSIER sur XAUUSD.
           - Inflation élevée (CPI/PCE) : distingue l'effet hawkish Fed court terme (baissier) vs couverture inflation/stagflation.
           - Tensions géopolitiques / aversion au risque -> flux valeur refuge HAUSSIER sur XAUUSD.
        3. Lisibilité scalping : phrases courtes, directes, précises, en français.
        4. Ne jamais inventer de chiffres ou de prix absents des textes fournis.
    """.trimIndent()

    private val macroFactorEnum = JSONArray(
        listOf(
            "TAUX_DIRECTEURS",
            "INFLATION",
            "USD_DXY",
            "RENDEMENTS_REELS",
            "GEOPOLITIQUE",
            "BANQUES_CENTRALES",
            "DONNEES_ECO"
        )
    )

    private val biasEnum = JSONArray(listOf("HAUSSIER", "BAISSIER", "NEUTRE"))
    private val horizonEnum = JSONArray(listOf("TRES_COURT_TERME", "INTRADAY", "COURT_TERME"))

    private val batchArticleSchema: JSONObject by lazy {
        val articleProps = JSONObject()
            .put("id", JSONObject().put("type", "STRING").put("description", "Identifiant exact de l'article fourni"))
            .put("isRelevantToXau", JSONObject().put("type", "BOOLEAN").put("description", "True si la news a un lien réel avec l'or ou ses facteurs macro"))
            .put("summaryFr", JSONObject().put("type", "STRING").put("description", "Résumé ultra-concis en français (1-2 phrases max, lisible en 3 secondes)"))
            .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum).put("description", "Biais directionnel probable sur XAUUSD"))
            .put("conviction", JSONObject().put("type", "INTEGER").put("description", "Niveau de conviction de 0 à 100"))
            .put("economicReasonFr", JSONObject().put("type", "STRING").put("description", "Mécanisme économique précis expliquant le biais sur l'or"))
            .put("horizon", JSONObject().put("type", "STRING").put("enum", horizonEnum).put("description", "Horizon temporel d'impact pour le scalping"))
            .put(
                "macroFactors",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "STRING").put("enum", macroFactorEnum))
                    .put("description", "Facteurs macro impactés")
            )
            .put("impactScore", JSONObject().put("type", "INTEGER").put("description", "Score d'impact scalping de 1 (faible) à 10 (majeur)"))

        val articleItemSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", articleProps)
            .put(
                "required",
                JSONArray(
                    listOf(
                        "id",
                        "isRelevantToXau",
                        "summaryFr",
                        "bias",
                        "conviction",
                        "economicReasonFr",
                        "horizon",
                        "macroFactors",
                        "impactScore"
                    )
                )
            )

        JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject().put(
                    "analyses",
                    JSONObject()
                        .put("type", "ARRAY")
                        .put("items", articleItemSchema)
                        .put("description", "Liste des analyses fondamentales par article")
                )
            )
            .put("required", JSONArray(listOf("analyses")))
    }

    private val synthesisSchema: JSONObject by lazy {
        val driverItemProps = JSONObject()
            .put("factor", JSONObject().put("type", "STRING").put("enum", macroFactorEnum))
            .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum))
            .put("noteFr", JSONObject().put("type", "STRING").put("description", "Synthèse en 1 phrase courte de l'état actuel de ce facteur"))

        val driverItemSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", driverItemProps)
            .put("required", JSONArray(listOf("factor", "bias", "noteFr")))

        val rootProps = JSONObject()
            .put("globalBias", JSONObject().put("type", "STRING").put("enum", biasEnum).put("description", "Biais fondamental global actuel sur XAUUSD"))
            .put("globalConviction", JSONObject().put("type", "INTEGER").put("description", "Conviction globale de 0 à 100"))
            .put("sessionHeadlineFr", JSONObject().put("type", "STRING").put("description", "Titre synthétique court de la session XAUUSD (max 10 mots)"))
            .put("sessionBriefFr", JSONObject().put("type", "STRING").put("description", "Synthèse opérationnelle scalping en 2-3 phrases"))
            .put("scalpingRiskAlertFr", JSONObject().put("type", "STRING").put("description", "Alerte volatilité / catalyseur macro imminent à surveiller en scalping"))
            .put(
                "drivers",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", driverItemSchema)
                    .put("description", "État synthétique des 4 à 6 facteurs macro majeurs pour l'or")
            )

        JSONObject()
            .put("type", "OBJECT")
            .put("properties", rootProps)
            .put(
                "required",
                JSONArray(
                    listOf(
                        "globalBias",
                        "globalConviction",
                        "sessionHeadlineFr",
                        "sessionBriefFr",
                        "scalpingRiskAlertFr",
                        "drivers"
                    )
                )
            )
    }

    private fun buildRequestPayload(
        userPrompt: String,
        responseSchema: JSONObject,
        maxOutputTokens: Int,
        thinkingLevel: String?
    ): String {
        val generationConfig = JSONObject()
            .put("responseMimeType", "application/json")
            .put("responseSchema", responseSchema)
            .put("maxOutputTokens", maxOutputTokens)

        if (!thinkingLevel.isNullOrBlank()) {
            generationConfig.put(
                "thinkingConfig",
                JSONObject().put("thinkingLevel", thinkingLevel)
            )
        }

        val body = JSONObject()
            .put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPromptText))
                )
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                )
            )
            .put("generationConfig", generationConfig)

        return body.toString()
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    private fun extractApiErrorDetails(rawBody: String): String {
        return try {
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optString("message").orEmpty().ifBlank { rawBody }
        } catch (_: Exception) {
            rawBody
        }
    }

    private fun isKeyAuthenticationError(httpCode: Int, details: String): Boolean {
        if (httpCode == 401 || httpCode == 403) return true
        if (httpCode == 400) {
            val lower = details.lowercase()
            return "api key" in lower || "api_key" in lower || "invalid key" in lower
        }
        return false
    }

    private fun shouldRetryOnNextModel(httpCode: Int, details: String): Boolean {
        if (isKeyAuthenticationError(httpCode, details)) return false
        if (httpCode in setOf(404, 429, 500, 502, 503, 504)) return true
        if (httpCode == 400) {
            val lower = details.lowercase()
            return "model" in lower || "thinking" in lower || "not found" in lower || "supported" in lower
        }
        return false
    }

    private fun formatHttpErrorFr(httpCode: Int, rawDetails: String): String {
        val cleanDetails = rawDetails.trim().take(220)
        return when {
            isKeyAuthenticationError(httpCode, cleanDetails) ->
                "Clé API Gemini invalide ou refusée (HTTP $httpCode). Vérifiez votre clé dans l'onglet Sources."
            httpCode == 429 ->
                "Quota Gemini temporairement atteint (HTTP 429). Réessayez dans quelques instants."
            httpCode in setOf(500, 502, 503, 504) ->
                "Service Gemini temporairement indisponible (HTTP $httpCode). Réessayez dans un instant."
            else ->
                "Erreur API Gemini (HTTP $httpCode) : ${cleanDetails.ifBlank { "requête refusée" }}"
        }
    }

    private fun extractGeneratedJsonText(rawResponseBody: String): String {
        val root = JSONObject(rawResponseBody)
        val candidates = root.optJSONArray("candidates")
            ?: throw GeminiApiException(null, "Réponse Gemini invalide : aucun candidat retourné.")

        if (candidates.length() == 0) {
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            val suffix = if (blockReason.isNotBlank()) " ($blockReason)" else ""
            throw GeminiApiException(null, "Réponse Gemini bloquée ou vide$suffix.")
        }

        val firstCandidate = candidates.getJSONObject(0)
        val parts = firstCandidate.optJSONObject("content")?.optJSONArray("parts")
            ?: throw GeminiApiException(null, "Réponse Gemini vide.")

        val textBuffer = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text")
            if (text.isNotBlank()) {
                textBuffer.append(text)
            }
        }

        var cleaned = textBuffer.toString().trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        if (cleaned.isBlank()) {
            throw GeminiApiException(null, "Le modèle Gemini a renvoyé un texte vide.")
        }
        return cleaned
    }

    private suspend fun executeGenerateContent(
        apiKey: String,
        userPrompt: String,
        responseSchema: JSONObject,
        maxOutputTokens: Int
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw GeminiMissingKeyException()
        }

        var lastException: Exception? = null

        for ((index, attempt) in modelChain.withIndex()) {
            currentCoroutineContext().ensureActive()
            val client = if (index == 0) primaryHttpClient else fallbackHttpClient
            val payload = buildRequestPayload(
                userPrompt = userPrompt,
                responseSchema = responseSchema,
                maxOutputTokens = maxOutputTokens,
                thinkingLevel = attempt.thinkingLevel
            )
            val request = Request.Builder()
                .url("$GEMINI_API_BASE/${attempt.modelName}:generateContent")
                .header("x-goog-api-key", trimmedKey)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                val jsonText = withTimeout(attempt.timeoutMs) {
                    client.newCall(request).awaitResponse().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val details = extractApiErrorDetails(bodyStr)
                            Log.w(TAG, "Model ${attempt.modelName} HTTP ${response.code}: $details")
                            val err = GeminiApiException(
                                httpCode = response.code,
                                message = formatHttpErrorFr(response.code, details)
                            )
                            if (!shouldRetryOnNextModel(response.code, details)) {
                                throw err
                            }
                            throw RetryableModelException(err)
                        }
                        extractGeneratedJsonText(bodyStr)
                    }
                }
                return@withContext jsonText
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Model ${attempt.modelName} timed out after ${attempt.timeoutMs}ms; trying fallback", e)
                lastException = GeminiApiException(null, "Délai dépassé sur ${attempt.modelName}.", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RetryableModelException) {
                Log.w(TAG, "Model ${attempt.modelName} hit fallback-eligible error: ${e.causeError.message}")
                lastException = e.causeError
                if (e.causeError.httpCode in setOf(429, 503) && index < modelChain.lastIndex) {
                    delay(1_200L)
                }
            } catch (e: GeminiApiException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Network/IO failure on ${attempt.modelName}", e)
                lastException = GeminiApiException(null, "Erreur réseau vers Gemini : ${e.localizedMessage ?: "connexion interrompue"}.", e)
            } catch (e: Exception) {
                Log.w(TAG, "Unexpected failure on ${attempt.modelName}", e)
                lastException = e
            }
        }

        throw lastException ?: GeminiApiException(null, "Impossible d'obtenir une réponse des modèles Gemini.")
    }

    private class RetryableModelException(val causeError: GeminiApiException) : Exception(causeError.message, causeError)

    suspend fun analyzeBatch(
        rawItems: List<RawNewsItem>,
        apiKey: String
    ): List<AnalyzedArticleOutput> {
        if (rawItems.isEmpty()) return emptyList()

        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'UTC'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val itemsPrompt = buildString {
            appendLine("Analyse les actualités financières suivantes uniquement sous l'angle de leur impact sur le scalping XAUUSD.")
            appendLine("Retourne une entrée par article avec le même champ `id` exact.")
            appendLine()
            rawItems.forEach { item ->
                appendLine("---")
                appendLine("id: ${item.id}")
                appendLine("source: ${item.sourceName}")
                appendLine("publié: ${timeFmt.format(Date(item.publishedAtEpochMs))}")
                appendLine("titre: ${item.title}")
                if (item.snippet.isNotBlank()) {
                    appendLine("extrait: ${item.snippet}")
                }
            }
        }

        val jsonText = executeGenerateContent(
            apiKey = apiKey,
            userPrompt = itemsPrompt,
            responseSchema = batchArticleSchema,
            maxOutputTokens = 8192
        )

        val root = JSONObject(jsonText)
        val arr = root.getJSONArray("analyses")
        val results = mutableListOf<AnalyzedArticleOutput>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val id = obj.getString("id")
            val factorsArr = obj.optJSONArray("macroFactors")
            val factors = mutableListOf<MacroFactor>()
            if (factorsArr != null) {
                for (j in 0 until factorsArr.length()) {
                    MacroFactor.fromRaw(factorsArr.optString(j))?.let { factors.add(it) }
                }
            }
            results.add(
                AnalyzedArticleOutput(
                    id = id,
                    summaryFr = obj.optString("summaryFr").trim(),
                    bias = DirectionalBias.fromRaw(obj.optString("bias")),
                    conviction = obj.optInt("conviction", 50).coerceIn(0, 100),
                    economicReasonFr = obj.optString("economicReasonFr").trim(),
                    horizon = ScalpingHorizon.fromRaw(obj.optString("horizon")),
                    macroFactors = factors.distinct(),
                    impactScore = obj.optInt("impactScore", 5).coerceIn(1, 10),
                    isRelevantToXau = obj.optBoolean("isRelevantToXau", true)
                )
            )
        }
        return results
    }

    suspend fun synthesizeSession(
        articles: List<NewsArticle>,
        upcomingEvents: List<EconomicEvent>,
        sourceHash: String,
        apiKey: String
    ): SessionSynthesis {
        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'UTC'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val topArticles = articles
            .filter { it.isAnalyzed }
            .sortedByDescending { it.impactScore * 1_000_000L + (it.publishedAtEpochMs / 1000L) }
            .take(12)

        val nextEvents = upcomingEvents
            .filter { it.scheduledAtEpochMs >= System.currentTimeMillis() - 3_600_000L }
            .take(8)

        val prompt = buildString {
            appendLine("Produis le tableau de bord synthétique global XAUUSD pour une session de scalping immédiate.")
            appendLine("Heure actuelle UTC : ${timeFmt.format(Date())}")
            appendLine()
            appendLine("=== DERNIÈRES ACTUALITÉS ANALYSÉES (${topArticles.size}) ===")
            topArticles.forEach { a ->
                appendLine("- [${a.bias.shortFr} | Conv ${a.conviction}% | Impact ${a.impactScore}/10 | ${a.horizon.labelFr}] ${a.summaryFr} (Source: ${a.sourceName}, ${timeFmt.format(Date(a.publishedAtEpochMs))})")
            }
            appendLine()
            appendLine("=== PROCHAINS ÉVÉNEMENTS ÉCONOMIQUES ===")
            if (nextEvents.isEmpty()) {
                appendLine("Aucun événement calendrier à venir dans le flux.")
            } else {
                nextEvents.forEach { ev ->
                    appendLine("- ${timeFmt.format(Date(ev.scheduledAtEpochMs))} | ${ev.country} | Impact ${ev.impact.labelFr} | ${ev.title} (Prévision: ${ev.forecast.ifBlank { "N/D" }}, Précédent: ${ev.previous.ifBlank { "N/D" }})")
                }
            }
            appendLine()
            appendLine("Évalue les facteurs clés (TAUX_DIRECTEURS, INFLATION, USD_DXY, RENDEMENTS_REELS, GEOPOLITIQUE, BANQUES_CENTRALES, DONNEES_ECO) sur la base exclusive de ces données réelles.")
        }

        val jsonText = executeGenerateContent(
            apiKey = apiKey,
            userPrompt = prompt,
            responseSchema = synthesisSchema,
            maxOutputTokens = 4096
        )

        val root = JSONObject(jsonText)
        val driversArr = root.optJSONArray("drivers")
        val drivers = mutableListOf<MacroDriverStatus>()
        if (driversArr != null) {
            for (i in 0 until driversArr.length()) {
                val obj = driversArr.optJSONObject(i) ?: continue
                val factor = MacroFactor.fromRaw(obj.optString("factor")) ?: continue
                drivers.add(
                    MacroDriverStatus(
                        factor = factor,
                        bias = DirectionalBias.fromRaw(obj.optString("bias")),
                        noteFr = obj.optString("noteFr").trim()
                    )
                )
            }
        }

        return SessionSynthesis(
            globalBias = DirectionalBias.fromRaw(root.optString("globalBias")),
            globalConviction = root.optInt("globalConviction", 50).coerceIn(0, 100),
            sessionHeadlineFr = root.optString("sessionHeadlineFr").trim(),
            sessionBriefFr = root.optString("sessionBriefFr").trim(),
            drivers = drivers,
            scalpingRiskAlertFr = root.optString("scalpingRiskAlertFr").trim(),
            generatedAtEpochMs = System.currentTimeMillis(),
            analyzedArticleCount = topArticles.size,
            sourceHash = sourceHash
        )
    }
}
