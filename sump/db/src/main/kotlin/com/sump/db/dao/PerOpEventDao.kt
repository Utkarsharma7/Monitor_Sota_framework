package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.PerOpEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PerOpEventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PerOpEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<PerOpEventEntity>)

    @Query("SELECT * FROM per_op_events WHERE run_id = :runId ORDER BY timestamp_ns ASC")
    suspend fun getByRunId(runId: String): List<PerOpEventEntity>

    @Query("SELECT * FROM per_op_events WHERE run_id = :runId AND phase = :phase ORDER BY duration_us DESC")
    suspend fun getByPhase(runId: String, phase: String): List<PerOpEventEntity>

    @Query("""
        SELECT op_name, SUM(duration_us) as total_us, COUNT(*) as call_count, AVG(duration_us) as avg_us
        FROM per_op_events 
        WHERE run_id = :runId AND backend_tag = :backend
        GROUP BY op_name 
        ORDER BY total_us DESC
    """)
    suspend fun getOpSummary(runId: String, backend: String): List<OpSummary>

    @Query("""
        SELECT op_name, kernel_name, SUM(duration_us) as total_us, COUNT(*) as call_count
        FROM per_op_events 
        WHERE run_id = :runId AND backend_tag = :backend
        GROUP BY op_name, kernel_name 
        ORDER BY total_us DESC
        LIMIT :limit
    """)
    suspend fun getTopOps(runId: String, backend: String, limit: Int = 20): List<OpKernelSummary>

    @Query("SELECT COUNT(*) FROM per_op_events WHERE run_id = :runId")
    suspend fun countByRun(runId: String): Int

    @Query("DELETE FROM per_op_events WHERE run_id = :runId")
    suspend fun deleteByRunId(runId: String)
}

data class OpSummary(
    @ColumnInfo(name = "op_name") val opName: String,
    @ColumnInfo(name = "total_us") val totalUs: Double,
    @ColumnInfo(name = "call_count") val callCount: Int,
    @ColumnInfo(name = "avg_us") val avgUs: Double
)

data class OpKernelSummary(
    @ColumnInfo(name = "op_name") val opName: String,
    @ColumnInfo(name = "kernel_name") val kernelName: String?,
    @ColumnInfo(name = "total_us") val totalUs: Double,
    @ColumnInfo(name = "call_count") val callCount: Int
)
