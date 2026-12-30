package com.example.ai

import android.util.Log
import com.example.data.local.DataUsageTracker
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

data class AnalyzedCalendarOutput(
    val id: String,
    val bias: DirectionalBias,
    val conviction: Int,
    val summaryFr: String,
    val scenarioFr: String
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
        .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
        .build()

    private val fallbackHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
        .build()

    private val fallbackStaticModels = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3-flash-preview",
        "gemini-3.1-flash-lite-preview",
        "gemini-2.5-flash-lite",
        "gemini-flash-latest",
        "gemini-3.8-flash",
        "gemini-4-hydrogen",
        "gemini-2.5-pro"
    )

    @Volatile
    private var cachedModelsKeyHash: Int = 0
    @Volatile
    private var cachedDiscoveredModels: List<String> = emptyList()
    @Volatile
    private var cachedModelsFetchedAtMs: Long = 0L

    private fun preferredThinkingLevel(modelName: String): String? {
        val lower = modelName.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("gemini-3.5-flash-lite") -> "MINIMAL"
            lower.startsWith("gemini-3.1-flash-lite") -> "MINIMAL"
            lower.startsWith("gemini-3") || lower.startsWith("gemini-4") -> "LOW"
            else -> null
        }
    }

    private fun rankModelPriority(modelName: String): Int {
        val lower = modelName.lowercase(Locale.ROOT)
        return when {
            lower == "gemini-3.5-flash-lite" -> 10
            lower.startsWith("gemini-3.5-flash-lite") -> 12
            lower == "gemini-3.1-flash-lite-preview" -> 15
            lower.startsWith("gemini-3.1-flash-lite") -> 17
            lower == "gemini-3-flash-preview" || lower == "gemini-3-flash" -> 20
            lower == "gemini-3.8-flash" -> 24
            lower == "gemini-3.6-flash" -> 28
            lower == "gemini-2.5-flash-lite" -> 32
            lower.startsWith("gemini-2.5-flash-lite") -> 34
            lower == "gemini-flash-lite-latest" -> 38
            lower == "gemini-flash-latest" -> 42
            lower == "gemini-4-hydrogen" -> 46
            lower == "gemini-4-neon" -> 50
            lower.startsWith("gemini-3.5-flash") -> 54
            lower == "gemini-2.5-flash" -> 58
            lower == "gemini-3.1-pro-preview" -> 64
            lower == "gemini-2.5-pro" -> 68
            lower == "gemini-4-carbon" -> 72
            "flash-lite" in lower -> 76
            "flash" in lower -> 82
            "pro" in lower -> 88
            else -> 95
        }
    }

    private fun isEligibleTextModel(modelName: String): Boolean {
        val lower = modelName.lowercase(Locale.ROOT)
        if (!lower.startsWith("gemini-")) return false
        val blockedTokens = listOf(
            "embedding", "imagen", "veo", "tts", "native-audio", "audio",
            "robotics", "computer-use", "customtools", "deep-research",
            "live", "image", "aqa", "bisoci", "learnlm"
        )
        return blockedTokens.none { it in lower }
    }

    private suspend fun discoverModelChain(trimmedKey: String): List<ModelAttempt> {
        val now = System.currentTimeMillis()
        val keyHash = trimmedKey.hashCode()
        val cached = cachedDiscoveredModels
        val models = if (cached.isNotEmpty() && cachedModelsKeyHash == keyHash && (now - cachedModelsFetchedAtMs) < 10 * 60_000L) {
            cached
        } else {
            val discovered = fetchAvailableGenerateContentModels(trimmedKey)
            if (discovered.isNotEmpty()) {
                cachedModelsKeyHash = keyHash
                cachedDiscoveredModels = discovered
                cachedModelsFetchedAtMs = now
                discovered
            } else {
                fallbackStaticModels
            }
        }

        val ranked = models.distinct().sortedBy { rankModelPriority(it) }.take(7)
        val attempts = ranked.mapIndexed { idx, name ->
            ModelAttempt(
                modelName = name,
                thinkingLevel = preferredThinkingLevel(name),
                timeoutMs = if (idx == 0) 20_000L else 26_000L
            )
        }.toMutableList()

        val topModel = ranked.firstOrNull()
        if (topModel != null) {
            attempts.add(
                ModelAttempt(
                    modelName = topModel,
                    thinkingLevel = null,
                    timeoutMs = 32_000L
                )
            )
        }
        return attempts
    }

    private suspend fun fetchAvailableGenerateContentModels(trimmedKey: String): List<String> {
        val request = Request.Builder()
            .url("$GEMINI_API_BASE?pageSize=100")
            .header("x-goog-api-key", trimmedKey)
            .get()
            .build()

        return try {
            withTimeout(8_000L) {
                primaryHttpClient.newCall(request).awaitResponse().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val details = extractApiErrorDetails(bodyStr)
                        if (isKeyAuthenticationError(response.code, details)) {
                            throw GeminiApiException(
                                httpCode = response.code,
                                message = formatHttpErrorFr(response.code, details)
                            )
                        }
                        Log.w(TAG, "ListModels HTTP ${response.code}: $details")
                        return@withTimeout emptyList()
                    }
                    val root = JSONObject(bodyStr)
                    val arr = root.optJSONArray("models") ?: return@withTimeout emptyList()
                    val result = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGenerate = false
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                        if (!supportsGenerate) continue
                        val cleanName = obj.optString("name").removePrefix("models/").trim()
                        if (cleanName.isNotEmpty() && isEligibleTextModel(cleanName)) {
                            result.add(cleanName)
                        }
                    }
                    Log.i(TAG, "Discovered ${result.size} active Gemini models: ${result.take(10).joinToString()}")
                    result
                }
            }
        } catch (e: GeminiApiException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ListModels discovery failed, using static fallback list", e)
            emptyList()
        }
    }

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
            .put("globalConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier de conviction globale entre 0 et 100 (ex: 75 pour 75%, jamais 0 à 10)"))
            .put("scalpingBias", JSONObject().put("type", "STRING").put("enum", biasEnum).put("description", "Biais court terme Scalping M5-M15 (réaction aux dernières dépêches et annonces imminentes)"))
            .put("scalpingConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier de conviction Scalping M5-M15 entre 0 et 100 (ex: 70 pour 70%, jamais 0 à 10)"))
            .put("scalpingBriefFr", JSONObject().put("type", "STRING").put("description", "Consigne Scalping M5-M15 en 1 phrase courte et directe"))
            .put("intradayBias", JSONObject().put("type", "STRING").put("enum", biasEnum).put("description", "Biais Day Trading H1-H4 (tendance macro de la journée, DXY, US10Y, banques centrales)"))
            .put("intradayConviction", JSONObject().put("type", "INTEGER").put("description", "Pourcentage entier de conviction Day Trading H1-H4 entre 0 et 100 (ex: 75 pour 75%, jamais 0 à 10)"))
            .put("intradayBriefFr", JSONObject().put("type", "STRING").put("description", "Consigne Day Trading H1-H4 en 1 phrase courte et directe"))
            .put("sessionHeadlineFr", JSONObject().put("type", "STRING").put("description", "Titre synthétique court de la session XAUUSD (max 10 mots)"))
            .put("sessionBriefFr", JSONObject().put("type", "STRING").put("description", "Synthèse opérationnelle en 2 phrases"))
            .put("scalpingRiskAlertFr", JSONObject().put("type", "STRING").put("description", "Alerte volatilité / catalyseur macro imminent à surveiller"))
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
                        "scalpingBias",
                        "scalpingConviction",
                        "scalpingBriefFr",
                        "intradayBias",
                        "intradayConviction",
                        "intradayBriefFr",
                        "sessionHeadlineFr",
                        "sessionBriefFr",
                        "scalpingRiskAlertFr",
                        "drivers"
                    )
                )
            )
    }

    private val calendarAnalysisSchema: JSONObject by lazy {
        val eventProps = JSONObject()
            .put("id", JSONObject().put("type", "STRING").put("description", "Identifiant exact de l'événement"))
            .put("bias", JSONObject().put("type", "STRING").put("enum", biasEnum).put("description", "Direction probable sur XAUUSD selon Prév vs Préc ou Réel vs Prév"))
            .put("conviction", JSONObject().put("type", "INTEGER").put("description", "Conviction directionnelle de 0 à 100"))
            .put("summaryFr", JSONObject().put("type", "STRING").put("description", "Explication courte (1 phrase) du mécanisme macroéconomique sur XAUUSD"))
            .put("scenarioFr", JSONObject().put("type", "STRING").put("description", "Règle scalping directe pour l'annonce (ex: Si Réel > Prév : BAISSIER XAU | Si Réel < Prév : HAUSSIER XAU)"))

        val eventItemSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", eventProps)
            .put("required", JSONArray(listOf("id", "bias", "conviction", "summaryFr", "scenarioFr")))

        JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject().put(
                    "events",
                    JSONObject()
                        .put("type", "ARRAY")
                        .put("items", eventItemSchema)
                        .put("description", "Analyses directionnelles XAUUSD par événement calendrier")
                )
            )
            .put("required", JSONArray(listOf("events")))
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
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1)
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

        val modelChain = discoverModelChain(trimmedKey)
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
                if (lastException == null) {
                    lastException = GeminiApiException(null, "Délai dépassé sur ${attempt.modelName}.", e)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RetryableModelException) {
                Log.w(TAG, "Model ${attempt.modelName} hit fallback-eligible error: ${e.causeError.message}")
                val prevHttp = (lastException as? GeminiApiException)?.httpCode
                if (lastException == null || e.causeError.httpCode != 404 || prevHttp !in setOf(429, 500, 502, 503, 504)) {
                    lastException = e.causeError
                }
                if (e.causeError.httpCode in setOf(429, 500, 502, 503, 504) && index < modelChain.lastIndex) {
                    delay(minOf(2_500L, 700L * (index + 1)))
                }
            } catch (e: GeminiApiException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Network/IO failure on ${attempt.modelName}", e)
                if (lastException == null) {
                    lastException = GeminiApiException(null, "Erreur réseau vers Gemini : ${e.localizedMessage ?: "connexion interrompue"}.", e)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unexpected failure on ${attempt.modelName}", e)
                if (lastException == null) {
                    lastException = e
                }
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

        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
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
        apiKey: String,
        goldQuote: GoldSpotQuote? = null,
        confluence: MacroConfluenceSnapshot? = null
    ): SessionSynthesis {
        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }

        val topArticles = articles
            .filter { it.isAnalyzed }
            .sortedByDescending { it.impactScore * 1_000_000L + (it.publishedAtEpochMs / 1000L) }
            .take(12)

        val nextEvents = upcomingEvents
            .filter { it.scheduledAtEpochMs >= System.currentTimeMillis() - 3_600_000L }
            .take(8)

        val prompt = buildString {
            appendLine("Produis le tableau de bord synthétique global XAUUSD avec une DOUBLE lecture explicite :")
            appendLine("1. SCALPING (M5-M15) : biais très court terme selon les dernières dépêches urgentes et la volatilité immédiate.")
            appendLine("2. DAY TRADING (H1-H4) : biais directeur de la journée selon la macro (Fed, DXY, US10Y, banques centrales).")
            appendLine("Heure actuelle à Madagascar (EAT / UTC+3) : ${timeFmt.format(Date())}")
            appendLine("IMPORTANT : Toutes les heures citées dans ta réponse doivent être exclusivement à l'heure de Madagascar (EAT), jamais en UTC. Écris toujours le prix XAUUSD en USD ou $ (ex: 3 550.10 $), jamais suivi de EAT.")
            if (goldQuote != null || confluence?.dxy != null || confluence?.us10y != null || confluence?.keyLevels?.hasAnyLevel == true) {
                appendLine()
                appendLine("=== CONTEXTE MARCHÉ LIVE (CONFLUENCE) ===")
                goldQuote?.let {
                    appendLine("- XAUUSD Spot: ${String.format(Locale.US, "%.2f", it.price)} $ (${String.format(Locale.US, "%+.2f%%", it.changePercent)})")
                }
                confluence?.dxy?.let {
                    appendLine("- DXY (Dollar Index): ${String.format(Locale.US, "%.2f", it.value)} (${String.format(Locale.US, "%+.2f%%", it.changePercent)})")
                }
                confluence?.us10y?.let {
                    appendLine("- US10Y (Taux US 10 ans): ${String.format(Locale.US, "%.2f%%", it.value)} (${String.format(Locale.US, "%+.2f%%", it.changePercent)})")
                }
                confluence?.keyLevels?.let { lvl ->
                    val parts = buildList {
                        lvl.todayOpen?.let { add("Open=${String.format(Locale.US, "%.2f", it)}") }
                        lvl.previousDayHigh?.let { add("PDH=${String.format(Locale.US, "%.2f", it)}") }
                        lvl.previousDayLow?.let { add("PDL=${String.format(Locale.US, "%.2f", it)}") }
                        lvl.asianRangeHigh?.let { add("AsieH=${String.format(Locale.US, "%.2f", it)}") }
                        lvl.asianRangeLow?.let { add("AsieL=${String.format(Locale.US, "%.2f", it)}") }
                    }
                    if (parts.isNotEmpty()) appendLine("- Niveaux clés: ${parts.joinToString(" | ")}")
                }
            }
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

        val globalBias = DirectionalBias.fromRaw(root.optString("globalBias"))
        val globalConviction = normalizeConviction(root.optInt("globalConviction", 50))

        return SessionSynthesis(
            globalBias = globalBias,
            globalConviction = globalConviction,
            sessionHeadlineFr = root.optString("sessionHeadlineFr").trim(),
            sessionBriefFr = root.optString("sessionBriefFr").trim(),
            drivers = drivers,
            scalpingRiskAlertFr = root.optString("scalpingRiskAlertFr").trim(),
            generatedAtEpochMs = System.currentTimeMillis(),
            analyzedArticleCount = topArticles.size,
            sourceHash = sourceHash,
            scalpingBias = DirectionalBias.fromRaw(root.optString("scalpingBias").ifBlank { globalBias.name }),
            scalpingConviction = normalizeConviction(root.optInt("scalpingConviction", globalConviction)),
            scalpingBriefFr = root.optString("scalpingBriefFr").trim(),
            intradayBias = DirectionalBias.fromRaw(root.optString("intradayBias").ifBlank { globalBias.name }),
            intradayConviction = normalizeConviction(root.optInt("intradayConviction", globalConviction)),
            intradayBriefFr = root.optString("intradayBriefFr").trim()
        )
    }

    private fun normalizeConviction(raw: Int): Int {
        val clamped = raw.coerceIn(0, 100)
        return if (clamped in 1..10) clamped * 10 else clamped
    }

    suspend fun analyzeCalendarEvents(
        events: List<EconomicEvent>,
        apiKey: String
    ): List<AnalyzedCalendarOutput> {
        if (events.isEmpty()) return emptyList()

        val timeFmt = SimpleDateFormat("dd/MM HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }

        val prompt = buildString {
            appendLine("Analyse les annonces économiques majeures suivantes (NFP, CPI, PCE, FOMC, Fed, PIB, ISM, banques centrales) exclusivement pour anticiper leur direction sur l'or (XAUUSD) en scalping.")
            appendLine("Consignes précises :")
            appendLine("- Retourne une entrée par événement avec le même `id` exact.")
            appendLine("- Exprime toute heure mentionnée uniquement à l'heure de Madagascar (EAT / UTC+3), jamais en UTC.")
            appendLine("- Si le chiffre `Réel` est déjà publié : base le biais sur l'écart réel entre `Réel` et `Prévision` (surprise hawkish/USD fort -> BAISSIER XAUUSD ; surprise dovish/USD faible -> HAUSSIER XAUUSD).")
            appendLine("- Si l'annonce est à venir (`Réel` absent) : évalue le biais attendu selon `Prévision` vs `Précédent` (ou `NEUTRE` si attente en ligne / binaire comme FOMC) et indique dans `scenarioFr` la règle exacte de déclenchement (ex: 'Si Réel < Prév → HAUSSIER XAU | Si Réel > Prév → BAISSIER XAU', ou pour chômage 'Si Réel > Prév → HAUSSIER XAU | Si Réel < Prév → BAISSIER XAU').")
            appendLine("- Fais très attention à la logique inverse du taux de chômage / inscriptions chômage (chômage en hausse = économie plus faible = HAUSSIER XAUUSD) vs inflation/NFP/PIB/taux (plus fort = hawkish = BAISSIER XAUUSD).")
            appendLine("- Ne jamais inventer de chiffres absents.")
            appendLine()
            events.forEach { ev ->
                appendLine("---")
                appendLine("id: ${ev.id}")
                appendLine("devise: ${ev.country}")
                appendLine("impact: ${ev.impact.labelFr}")
                appendLine("date: ${timeFmt.format(Date(ev.scheduledAtEpochMs))}")
                appendLine("titre: ${ev.title}")
                appendLine("réel: ${ev.actual.ifBlank { "Non publié" }}")
                appendLine("prévision: ${ev.forecast.ifBlank { "N/D" }}")
                appendLine("précédent: ${ev.previous.ifBlank { "N/D" }}")
            }
        }

        val jsonText = executeGenerateContent(
            apiKey = apiKey,
            userPrompt = prompt,
            responseSchema = calendarAnalysisSchema,
            maxOutputTokens = 4096
        )

        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("events") ?: return emptyList()
        val results = mutableListOf<AnalyzedCalendarOutput>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (id.isEmpty()) continue
            results.add(
                AnalyzedCalendarOutput(
                    id = id,
                    bias = DirectionalBias.fromRaw(obj.optString("bias")),
                    conviction = obj.optInt("conviction", 50).coerceIn(0, 100),
                    summaryFr = obj.optString("summaryFr").trim(),
                    scenarioFr = obj.optString("scenarioFr").trim()
                )
            )
        }
        return results
    }
}
