package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "per_op_events",
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["run_id"],
            childColumns = ["run_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["run_id"]),
        Index(value = ["op_name"]),
        Index(value = ["run_id", "phase"])
    ]
)
data class PerOpEventEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "op_event_id")
    val opEventId: Long = 0,

    @ColumnInfo(name = "run_id")
    val runId: String,

    @ColumnInfo(name = "phase")
    val phase: String,

    @ColumnInfo(name = "op_name")
    val opName: String,

    @ColumnInfo(name = "kernel_name")
    val kernelName: String? = null,

    @ColumnInfo(name = "duration_us")
    val durationUs: Double,

    @ColumnInfo(name = "input_shapes_json")
    val inputShapesJson: String = "[]",

    @ColumnInfo(name = "backend_tag")
    val backendTag: String,

    @ColumnInfo(name = "timestamp_ns")
    val timestampNs: Long,

    @ColumnInfo(name = "metadata_json")
    val metadataJson: String = "{}"
)
