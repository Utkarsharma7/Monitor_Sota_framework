package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.EvalResultEntity

@Dao
interface EvalResultDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(eval: EvalResultEntity): Long

    @Query("SELECT * FROM eval_results WHERE run_id = :runId")
    suspend fun getByRunId(runId: String): List<EvalResultEntity>

    @Query("SELECT * FROM eval_results WHERE eval_name = :evalName ORDER BY score DESC")
    suspend fun getByEvalName(evalName: String): List<EvalResultEntity>

    @Query("DELETE FROM eval_results WHERE run_id = :runId")
    suspend fun deleteByRunId(runId: String)
}
