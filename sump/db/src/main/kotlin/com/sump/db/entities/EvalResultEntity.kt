package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "eval_results",
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["run_id"],
            childColumns = ["run_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["run_id"])]
)
data class EvalResultEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "eval_id")
    val evalId: Long = 0,

    @ColumnInfo(name = "run_id")
    val runId: String,

    @ColumnInfo(name = "eval_name")
    val evalName: String,

    @ColumnInfo(name = "score")
    val score: Double,

    @ColumnInfo(name = "score_unit")
    val scoreUnit: String,

    @ColumnInfo(name = "config_json")
    val configJson: String = "{}"
)
