package com.sump.db.dao

import androidx.room.*
import com.sump.db.entities.DeviceEntity

@Dao
interface DeviceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(device: DeviceEntity)

    @Query("SELECT * FROM devices WHERE device_id = :deviceId")
    suspend fun getById(deviceId: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE adb_serial = :serial")
    suspend fun getBySerial(serial: String): DeviceEntity?

    @Query("SELECT * FROM devices ORDER BY model ASC")
    suspend fun getAll(): List<DeviceEntity>

    @Query("DELETE FROM devices WHERE device_id = :deviceId")
    suspend fun delete(deviceId: String)
}
