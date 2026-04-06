package com.sump.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey
    @ColumnInfo(name = "device_id")
    val deviceId: String,

    @ColumnInfo(name = "adb_serial")
    val adbSerial: String,

    @ColumnInfo(name = "model")
    val model: String,

    @ColumnInfo(name = "manufacturer")
    val manufacturer: String,

    @ColumnInfo(name = "soc_model")
    val socModel: String,

    @ColumnInfo(name = "android_api")
    val androidApi: Int,

    @ColumnInfo(name = "cpu_clusters_json")
    val cpuClustersJson: String,

    @ColumnInfo(name = "gpu_model")
    val gpuModel: String,

    @ColumnInfo(name = "total_ram_mb")
    val totalRamMb: Long,

    @ColumnInfo(name = "vulkan_version")
    val vulkanVersion: String? = null
)
