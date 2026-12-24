package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.MacroDriverStatus
import com.example.model.MacroFactor
import com.example.model.NewsArticle
import com.example.model.ScalpingHorizon
import com.example.model.SessionSynthesis
import com.example.model.SourceAvailability
import com.example.model.SourceCategory
import com.example.model.SourceHealth
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "cached_articles")
data class ArticleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val rawSnippet: String,
    val sourceId: String,
    val sourceName: String,
    val url: String,
    val publishedAtEpochMs: Long,
    val fetchedAtEpochMs: Long,
    val summaryFr: String,
    val bias: String,
    val conviction: Int,
    val economicReasonFr: String,
    val horizon: String,
    val macroFactorsCsv: String,
    val impactScore: Int,
    val isAnalyzed: Boolean,
    val analysisError: String?
) {
    fun toDomain(): NewsArticle {
        val factors = macroFactorsCsv.split(",")
            .mapNotNull { MacroFactor.fromRaw(it) }
            .distinct()
        return NewsArticle(
            id = id,
            title = title,
            rawSnippet = rawSnippet,
            sourceId = sourceId,
            sourceName = sourceName,
            url = url,
            publishedAtEpochMs = publishedAtEpochMs,
            fetchedAtEpochMs = fetchedAtEpochMs,
            summaryFr = summaryFr,
            bias = DirectionalBias.fromRaw(bias),
            conviction = conviction,
            economicReasonFr = economicReasonFr,
            horizon = ScalpingHorizon.fromRaw(horizon),
            macroFactors = factors,
            impactScore = impactScore,
            isAnalyzed = isAnalyzed,
            analysisError = analysisError
        )
    }

    companion object {
        fun fromDomain(article: NewsArticle): ArticleEntity = ArticleEntity(
            id = article.id,
            title = article.title,
            rawSnippet = article.rawSnippet,
            sourceId = article.sourceId,
            sourceName = article.sourceName,
            url = article.url,
            publishedAtEpochMs = article.publishedAtEpochMs,
            fetchedAtEpochMs = article.fetchedAtEpochMs,
            summaryFr = article.summaryFr,
            bias = article.bias.name,
            conviction = article.conviction,
            economicReasonFr = article.economicReasonFr,
            horizon = article.horizon.name,
            macroFactorsCsv = article.macroFactors.joinToString(",") { it.name },
            impactScore = article.impactScore,
            isAnalyzed = article.isAnalyzed,
            analysisError = article.analysisError
        )
    }
}

@Entity(tableName = "cached_calendar_events")
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val country: String,
    val impact: String,
    val scheduledAtEpochMs: Long,
    val forecast: String,
    val previous: String,
    val actual: String,
    val aiBias: String? = null,
    val aiConviction: Int = 0,
    val aiSummaryFr: String = "",
    val aiScenarioFr: String = "",
    val isAiAnalyzed: Boolean = false,
    val aiContextHash: String = "",
    val revisedPrevious: String = "",
    val period: String = "",
    val source: String = "",
    val sourceUrl: String = "",
    val description: String = "",
    val category: String = "",
    val feedProvider: String = "",
    val updatedAtEpochMs: Long = 0L
) {
    fun toDomain(): EconomicEvent = EconomicEvent(
        id = id,
        title = title,
        country = country,
        impact = EventImpact.fromRaw(impact),
        scheduledAtEpochMs = scheduledAtEpochMs,
        forecast = forecast,
        previous = previous,
        actual = actual,
        aiBias = aiBias?.let { DirectionalBias.fromRaw(it) },
        aiConviction = aiConviction,
        aiSummaryFr = aiSummaryFr,
        aiScenarioFr = aiScenarioFr,
        isAiAnalyzed = isAiAnalyzed,
        aiContextHash = aiContextHash,
        revisedPrevious = revisedPrevious,
        period = period,
        source = source,
        sourceUrl = sourceUrl,
        description = description,
        category = category,
        feedProvider = feedProvider,
        updatedAtEpochMs = updatedAtEpochMs
    )

    companion object {
        fun fromDomain(event: EconomicEvent): CalendarEventEntity = CalendarEventEntity(
            id = event.id,
            title = event.title,
            country = event.country,
            impact = event.impact.name,
            scheduledAtEpochMs = event.scheduledAtEpochMs,
            forecast = event.forecast,
            previous = event.previous,
            actual = event.actual,
            aiBias = event.aiBias?.name,
            aiConviction = event.aiConviction,
            aiSummaryFr = event.aiSummaryFr,
            aiScenarioFr = event.aiScenarioFr,
            isAiAnalyzed = event.isAiAnalyzed,
            aiContextHash = event.aiContextHash,
            revisedPrevious = event.revisedPrevious,
            period = event.period,
            source = event.source,
            sourceUrl = event.sourceUrl,
            description = event.description,
            category = event.category,
            feedProvider = event.feedProvider,
            updatedAtEpochMs = event.updatedAtEpochMs
        )
    }
}

@Entity(tableName = "source_health")
data class SourceHealthEntity(
    @PrimaryKey val sourceId: String,
    val sourceName: String,
    val domain: String,
    val category: String,
    val availability: String,
    val itemCount: Int,
    val lastCheckedEpochMs: Long,
    val errorMessage: String?
) {
    fun toDomain(): SourceHealth = SourceHealth(
        sourceId = sourceId,
        sourceName = sourceName,
        domain = domain,
        category = runCatching { SourceCategory.valueOf(category) }.getOrDefault(SourceCategory.MARKET_WIRE),
        availability = runCatching { SourceAvailability.valueOf(availability) }.getOrDefault(SourceAvailability.UNAVAILABLE),
        itemCount = itemCount,
        lastCheckedEpochMs = lastCheckedEpochMs,
        errorMessage = errorMessage
    )

    companion object {
        fun fromDomain(h: SourceHealth): SourceHealthEntity = SourceHealthEntity(
            sourceId = h.sourceId,
            sourceName = h.sourceName,
            domain = h.domain,
            category = h.category.name,
            availability = h.availability.name,
            itemCount = h.itemCount,
            lastCheckedEpochMs = h.lastCheckedEpochMs,
            errorMessage = h.errorMessage
        )
    }
}

@Entity(tableName = "session_synthesis")
data class SessionSynthesisEntity(
    @PrimaryKey val id: Int = 1,
    val globalBias: String,
    val globalConviction: Int,
    val sessionHeadlineFr: String,
    val sessionBriefFr: String,
    val driversJson: String,
    val scalpingRiskAlertFr: String,
    val generatedAtEpochMs: Long,
    val analyzedArticleCount: Int,
    val sourceHash: String,
    val scalpingBias: String = globalBias,
    val scalpingConviction: Int = globalConviction,
    val scalpingBriefFr: String = "",
    val intradayBias: String = globalBias,
    val intradayConviction: Int = globalConviction,
    val intradayBriefFr: String = ""
) {
    fun toDomain(): SessionSynthesis {
        val drivers = mutableListOf<MacroDriverStatus>()
        runCatching {
            val arr = JSONArray(driversJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val factor = MacroFactor.fromRaw(obj.optString("factor")) ?: continue
                val bias = DirectionalBias.fromRaw(obj.optString("bias"))
                val note = obj.optString("noteFr")
                drivers.add(MacroDriverStatus(factor = factor, bias = bias, noteFr = note))
            }
        }
        return SessionSynthesis(
            globalBias = DirectionalBias.fromRaw(globalBias),
            globalConviction = globalConviction,
            sessionHeadlineFr = sessionHeadlineFr,
            sessionBriefFr = sessionBriefFr,
            drivers = drivers,
            scalpingRiskAlertFr = scalpingRiskAlertFr,
            generatedAtEpochMs = generatedAtEpochMs,
            analyzedArticleCount = analyzedArticleCount,
            sourceHash = sourceHash,
            scalpingBias = DirectionalBias.fromRaw(scalpingBias),
            scalpingConviction = scalpingConviction,
            scalpingBriefFr = scalpingBriefFr,
            intradayBias = DirectionalBias.fromRaw(intradayBias),
            intradayConviction = intradayConviction,
            intradayBriefFr = intradayBriefFr
        )
    }

    companion object {
        fun fromDomain(synthesis: SessionSynthesis): SessionSynthesisEntity {
            val arr = JSONArray()
            synthesis.drivers.forEach { d ->
                arr.put(
                    JSONObject().apply {
                        put("factor", d.factor.name)
                        put("bias", d.bias.name)
                        put("noteFr", d.noteFr)
                    }
                )
            }
            return SessionSynthesisEntity(
                id = 1,
                globalBias = synthesis.globalBias.name,
                globalConviction = synthesis.globalConviction,
                sessionHeadlineFr = synthesis.sessionHeadlineFr,
                sessionBriefFr = synthesis.sessionBriefFr,
                driversJson = arr.toString(),
                scalpingRiskAlertFr = synthesis.scalpingRiskAlertFr,
                generatedAtEpochMs = synthesis.generatedAtEpochMs,
                analyzedArticleCount = synthesis.analyzedArticleCount,
                sourceHash = synthesis.sourceHash,
                scalpingBias = synthesis.scalpingBias.name,
                scalpingConviction = synthesis.scalpingConviction,
                scalpingBriefFr = synthesis.scalpingBriefFr,
                intradayBias = synthesis.intradayBias.name,
                intradayConviction = synthesis.intradayConviction,
                intradayBriefFr = synthesis.intradayBriefFr
            )
        }
    }
}
