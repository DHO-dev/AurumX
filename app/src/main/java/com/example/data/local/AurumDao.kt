package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AurumDao {
    @Query("SELECT * FROM cached_articles ORDER BY publishedAtEpochMs DESC LIMIT 120")
    fun observeArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE id = :id LIMIT 1")
    fun observeArticleById(id: String): Flow<ArticleEntity?>

    @Query("SELECT * FROM cached_articles WHERE id IN (:ids)")
    suspend fun getArticlesByIds(ids: List<String>): List<ArticleEntity>

    @Query("SELECT * FROM cached_articles ORDER BY publishedAtEpochMs DESC LIMIT 20")
    suspend fun getRecentArticlesSnapshot(): List<ArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(items: List<ArticleEntity>)

    @Query("DELETE FROM cached_articles WHERE fetchedAtEpochMs < :olderThanEpochMs")
    suspend fun pruneOldArticles(olderThanEpochMs: Long)

    @Query("DELETE FROM cached_articles")
    suspend fun clearArticles()

    @Query("SELECT * FROM cached_calendar_events ORDER BY scheduledAtEpochMs ASC")
    fun observeCalendarEvents(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM cached_calendar_events ORDER BY scheduledAtEpochMs ASC")
    suspend fun getCalendarEventsSnapshot(): List<CalendarEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCalendarEvents(events: List<CalendarEventEntity>)

    @Query("DELETE FROM cached_calendar_events")
    suspend fun clearCalendarEvents()

    @Query("SELECT * FROM source_health ORDER BY sourceName ASC")
    fun observeSourceHealth(): Flow<List<SourceHealthEntity>>

    @Query("SELECT * FROM source_health WHERE sourceId = :sourceId LIMIT 1")
    suspend fun getSourceHealthById(sourceId: String): SourceHealthEntity?

    @Query("SELECT * FROM source_health")
    suspend fun getSourceHealthSnapshot(): List<SourceHealthEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSourceHealth(items: List<SourceHealthEntity>)

    @Query("SELECT * FROM session_synthesis WHERE id = 1 LIMIT 1")
    fun observeSessionSynthesis(): Flow<SessionSynthesisEntity?>

    @Query("SELECT * FROM session_synthesis WHERE id = 1 LIMIT 1")
    suspend fun getSessionSynthesisSnapshot(): SessionSynthesisEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionSynthesis(entity: SessionSynthesisEntity)

    @Query("DELETE FROM session_synthesis")
    suspend fun clearSynthesis()
}
