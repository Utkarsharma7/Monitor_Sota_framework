package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.RunEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RunDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: RunEntity)

    @Update
    suspend fun update(run: RunEntity)

    @Query("SELECT * FROM runs WHERE run_id = :runId")
    suspend fun getById(runId: String): RunEntity?

    @Query("SELECT * FROM runs ORDER BY start_ts DESC")
    fun getAllOrdered(): Flow<List<RunEntity>>

    @Query("SELECT * FROM runs ORDER BY start_ts DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 20): List<RunEntity>

    @Query("SELECT * FROM runs WHERE backend = :backend ORDER BY start_ts DESC")
    suspend fun getByBackend(backend: String): List<RunEntity>

    @Query("SELECT * FROM runs WHERE model_name = :modelName ORDER BY start_ts DESC")
    suspend fun getByModel(modelName: String): List<RunEntity>

    @Query("UPDATE runs SET end_ts = :endTs, status = :status, avg_ttft_ms = :avgTtft, avg_tps = :avgTps, p50_ttft_ms = :p50Ttft, p95_ttft_ms = :p95Ttft, p99_ttft_ms = :p99Ttft WHERE run_id = :runId")
    suspend fun completeRun(
        runId: String,
        endTs: Long,
        status: String,
        avgTtft: Double,
        avgTps: Double,
        p50Ttft: Double,
        p95Ttft: Double,
        p99Ttft: Double
    )

    @Query("DELETE FROM runs WHERE run_id = :runId")
    suspend fun delete(runId: String)

    @Query("SELECT COUNT(*) FROM runs")
    suspend fun count(): Int
}
