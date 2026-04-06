package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "metric_events",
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
        Index(value = ["category"]),
        Index(value = ["key"]),
        Index(value = ["backend_tag"]),
        Index(value = ["run_id", "category", "key"])
    ]
)
data class MetricEventEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "event_id")
    val eventId: Long = 0,

    @ColumnInfo(name = "run_id")
    val runId: String,

    @ColumnInfo(name = "timestamp_ns")
    val timestampNs: Long,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "key")
    val key: String,

    @ColumnInfo(name = "value")
    val value: Double,

    @ColumnInfo(name = "unit")
    val unit: String,

    @ColumnInfo(name = "backend_tag")
    val backendTag: String,

    @ColumnInfo(name = "phase")
    val phase: String? = null,

    @ColumnInfo(name = "metadata_json")
    val metadataJson: String = "{}"
)
