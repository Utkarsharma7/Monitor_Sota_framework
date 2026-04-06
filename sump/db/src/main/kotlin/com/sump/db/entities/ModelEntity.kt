package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey
    @ColumnInfo(name = "model_id")
    val modelId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "family")
    val family: String,

    @ColumnInfo(name = "param_count_b")
    val paramCountB: Float,

    @ColumnInfo(name = "quant_scheme")
    val quantScheme: String,

    @ColumnInfo(name = "weight_bits")
    val weightBits: Int,

    @ColumnInfo(name = "activation_bits")
    val activationBits: Int? = null,

    @ColumnInfo(name = "source_url")
    val sourceUrl: String? = null,

    @ColumnInfo(name = "sha256")
    val sha256: String? = null,

    @ColumnInfo(name = "file_size_bytes")
    val fileSizeBytes: Long = 0
)
