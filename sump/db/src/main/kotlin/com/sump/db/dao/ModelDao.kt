package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.ModelEntity

@Dao
interface ModelDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(model: ModelEntity)

    @Query("SELECT * FROM models WHERE model_id = :modelId")
    suspend fun getById(modelId: String): ModelEntity?

    @Query("SELECT * FROM models WHERE name = :name")
    suspend fun getByName(name: String): ModelEntity?

    @Query("SELECT * FROM models ORDER BY name ASC")
    suspend fun getAll(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE family = :family ORDER BY param_count_b ASC")
    suspend fun getByFamily(family: String): List<ModelEntity>

    @Query("DELETE FROM models WHERE model_id = :modelId")
    suspend fun delete(modelId: String)

    @Query("SELECT COUNT(*) FROM models")
    suspend fun count(): Int
}
