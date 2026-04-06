package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.MetricEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MetricEventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: MetricEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<MetricEventEntity>)

    @Query("SELECT * FROM metric_events WHERE run_id = :runId ORDER BY timestamp_ns ASC")
    suspend fun getByRunId(runId: String): List<MetricEventEntity>

    @Query("SELECT * FROM metric_events WHERE run_id = :runId ORDER BY timestamp_ns ASC")
    fun getByRunIdFlow(runId: String): Flow<List<MetricEventEntity>>

    @Query("SELECT * FROM metric_events WHERE run_id = :runId AND category = :category ORDER BY timestamp_ns ASC")
    suspend fun getByCategory(runId: String, category: String): List<MetricEventEntity>

    @Query("SELECT * FROM metric_events WHERE run_id = :runId AND key = :key ORDER BY timestamp_ns ASC")
    suspend fun getByKey(runId: String, key: String): List<MetricEventEntity>

    @Query("SELECT * FROM metric_events WHERE run_id = :runId AND backend_tag = :backend ORDER BY timestamp_ns ASC")
    suspend fun getByBackend(runId: String, backend: String): List<MetricEventEntity>

    @Query("""
        SELECT AVG(value) FROM metric_events 
        WHERE run_id = :runId AND key = :key AND backend_tag = :backend
    """)
    suspend fun getAverage(runId: String, key: String, backend: String): Double?

    @Query("""
        SELECT MIN(value) as min_val, MAX(value) as max_val, AVG(value) as avg_val, COUNT(*) as count
        FROM metric_events 
        WHERE run_id = :runId AND key = :key AND backend_tag = :backend
    """)
    suspend fun getStats(runId: String, key: String, backend: String): MetricStats?

    @Query("SELECT COUNT(*) FROM metric_events WHERE run_id = :runId")
    suspend fun countByRun(runId: String): Int

    @Query("DELETE FROM metric_events WHERE run_id = :runId")
    suspend fun deleteByRunId(runId: String)
}

data class MetricStats(
    @ColumnInfo(name = "min_val") val minVal: Double?,
    @ColumnInfo(name = "max_val") val maxVal: Double?,
    @ColumnInfo(name = "avg_val") val avgVal: Double?,
    @ColumnInfo(name = "count") val count: Int
)
