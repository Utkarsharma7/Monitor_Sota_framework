package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey
    @ColumnInfo(name = "run_id")
    val runId: String,

    @ColumnInfo(name = "backend")
    val backend: String,

    @ColumnInfo(name = "model_name")
    val modelName: String,

    @ColumnInfo(name = "model_family")
    val modelFamily: String = "",

    @ColumnInfo(name = "quant_scheme")
    val quantScheme: String,

    @ColumnInfo(name = "device_id")
    val deviceId: String,

    @ColumnInfo(name = "start_ts")
    val startTs: Long,

    @ColumnInfo(name = "end_ts")
    val endTs: Long? = null,

    @ColumnInfo(name = "num_runs")
    val numRuns: Int,

    @ColumnInfo(name = "warmup_runs")
    val warmupRuns: Int,

    @ColumnInfo(name = "max_tokens")
    val maxTokens: Int,

    @ColumnInfo(name = "config_json")
    val configJson: String,

    @ColumnInfo(name = "status")
    val status: String = "running", // running, completed, failed

    @ColumnInfo(name = "avg_ttft_ms")
    val avgTtftMs: Double? = null,

    @ColumnInfo(name = "avg_tps")
    val avgTps: Double? = null,

    @ColumnInfo(name = "p50_ttft_ms")
    val p50TtftMs: Double? = null,

    @ColumnInfo(name = "p95_ttft_ms")
    val p95TtftMs: Double? = null,

    @ColumnInfo(name = "p99_ttft_ms")
    val p99TtftMs: Double? = null,

    @ColumnInfo(name = "tags_json")
    val tagsJson: String = "{}"
)
