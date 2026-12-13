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
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.AppCheckToken
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "XauFundamentalAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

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

class XauFundamentalAnalyzer {

    private val systemPrompt = content {
        text(
            """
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
        )
    }

    private val batchArticleSchema = Schema.obj(
        properties = mapOf(
            "analyses" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Identifiant exact de l'article fourni"),
                        "isRelevantToXau" to Schema.boolean(description = "True si la news a un lien réel avec l'or ou ses facteurs macro"),
                        "summaryFr" to Schema.string(description = "Résumé ultra-concis en français (1-2 phrases max, lisible en 3 secondes)"),
                        "bias" to Schema.enumeration(
                            values = listOf("HAUSSIER", "BAISSIER", "NEUTRE"),
                            description = "Biais directionnel probable sur XAUUSD"
                        ),
                        "conviction" to Schema.integer(description = "Niveau de conviction de 0 à 100"),
                        "economicReasonFr" to Schema.string(description = "Mécanisme économique précis expliquant le biais sur l'or"),
                        "horizon" to Schema.enumeration(
                            values = listOf("TRES_COURT_TERME", "INTRADAY", "COURT_TERME"),
                            description = "Horizon temporel d'impact pour le scalping"
                        ),
                        "macroFactors" to Schema.array(
                            items = Schema.enumeration(
                                values = listOf(
                                    "TAUX_DIRECTEURS",
                                    "INFLATION",
                                    "USD_DXY",
                                    "RENDEMENTS_REELS",
                                    "GEOPOLITIQUE",
                                    "BANQUES_CENTRALES",
                                    "DONNEES_ECO"
                                )
                            ),
                            description = "Facteurs macro impactés"
                        ),
                        "impactScore" to Schema.integer(description = "Score d'impact scalping de 1 (faible) à 10 (majeur)")
                    )
                ),
                description = "Liste des analyses fondamentales par article"
            )
        )
    )

    private val synthesisSchema = Schema.obj(
        properties = mapOf(
            "globalBias" to Schema.enumeration(
                values = listOf("HAUSSIER", "BAISSIER", "NEUTRE"),
                description = "Biais fondamental global actuel sur XAUUSD"
            ),
            "globalConviction" to Schema.integer(description = "Conviction globale de 0 à 100"),
            "sessionHeadlineFr" to Schema.string(description = "Titre synthétique court de la session XAUUSD (max 10 mots)"),
            "sessionBriefFr" to Schema.string(description = "Synthèse opérationnelle scalping en 2-3 phrases"),
            "scalpingRiskAlertFr" to Schema.string(description = "Alerte volatilité / catalyseur macro imminent à surveiller en scalping"),
            "drivers" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "factor" to Schema.enumeration(
                            values = listOf(
                                "TAUX_DIRECTEURS",
                                "INFLATION",
                                "USD_DXY",
                                "RENDEMENTS_REELS",
                                "GEOPOLITIQUE",
                                "BANQUES_CENTRALES",
                                "DONNEES_ECO"
                            )
                        ),
                        "bias" to Schema.enumeration(values = listOf("HAUSSIER", "BAISSIER", "NEUTRE")),
                        "noteFr" to Schema.string(description = "Synthèse en 1 phrase courte de l'état actuel de ce facteur")
                    )
                ),
                description = "État synthétique des 4 à 6 facteurs macro majeurs pour l'or"
            )
        )
    )

    private fun buildBatchConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = batchArticleSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSynthesisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = synthesisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemPrompt,
            generationConfig = buildBatchConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemPrompt,
            generationConfig = buildBatchConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primarySynthesisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemPrompt,
            generationConfig = buildSynthesisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSynthesisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemPrompt,
            generationConfig = buildSynthesisConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isAppCheckFailure(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        return "app check" in message || "appcheck" in message
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    private suspend fun ensureValidAppCheckToken(forceRefresh: Boolean) {
        try {
            val appCheck = FirebaseAppCheck.getInstance()
            val token: AppCheckToken = withTimeout(12_000L) {
                appCheck.getAppCheckToken(forceRefresh).awaitResult()
            }
            val remainingMs = token.expireTimeMillis - System.currentTimeMillis()
            if (!forceRefresh && (token.token.isBlank() || remainingMs < 120_000L)) {
                Log.i(TAG, "App Check token near expiry (${remainingMs}ms); forcing refresh.")
                withTimeout(12_000L) {
                    appCheck.getAppCheckToken(true).awaitResult()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "App Check preflight refresh failed (force=$forceRefresh)", e)
            if (forceRefresh) throw e
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        ensureValidAppCheckToken(forceRefresh = false)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isAppCheckFailure(e)) {
                Log.w(TAG, "App Check error detected; forcing token refresh and retrying once", e)
                ensureValidAppCheckToken(forceRefresh = true)
                return try {
                    withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
                } catch (retryError: Exception) {
                    if (retryError is CancellationException) throw retryError
                    if (com.example.BuildConfig.DEBUG && isAppCheckFailure(retryError)) {
                        throw IllegalStateException(
                            "Jeton App Check Debug refusé sur appareil physique : utilisez AurumX-release-apk ou l'émulateur AI Studio (${retryError.localizedMessage}).",
                            retryError
                        )
                    }
                    throw retryError
                }
            }
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeBatch(rawItems: List<RawNewsItem>): List<AnalyzedArticleOutput> {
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

        val jsonText = runWithFallback(
            primary = primaryBatchModel,
            fallback = fallbackBatchModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(itemsPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Le modèle IA a renvoyé une réponse vide lors de l'analyse des actualités.")
        }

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
        sourceHash: String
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

        val jsonText = runWithFallback(
            primary = primarySynthesisModel,
            fallback = fallbackSynthesisModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Le modèle IA a renvoyé une synthèse vide.")
        }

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
