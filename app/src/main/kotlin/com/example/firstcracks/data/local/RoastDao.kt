package com.example.firstcracks.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface RoastDao {
    @Insert
    suspend fun insertSession(session: RoastSessionEntity): Long

    @Insert
    suspend fun insertReading(reading: TemperatureReadingEntity)

    @Insert
    suspend fun insertReadings(readings: List<TemperatureReadingEntity>)

    @Update
    suspend fun updateSession(session: RoastSessionEntity)

    @Update
    suspend fun updateReadings(readings: List<TemperatureReadingEntity>)

    @Delete
    suspend fun deleteSession(session: RoastSessionEntity)

    @Query("DELETE FROM temperature_readings WHERE id IN (:ids)")
    suspend fun deleteReadingsByIds(ids: List<Long>)

    @Query("SELECT * FROM roast_sessions ORDER BY roastDate DESC")
    fun getAllSessions(): Flow<List<RoastSessionEntity>>

    @Transaction
    @Query("SELECT * FROM roast_sessions WHERE id = :sessionId")
    fun getSessionWithReadings(sessionId: Long): Flow<RoastWithReadings?>

    @Transaction
    @Query("SELECT * FROM roast_sessions WHERE id = :sessionId")
    suspend fun getSessionWithReadingsOnce(sessionId: Long): RoastWithReadings?

    @Transaction
    @Query("SELECT * FROM roast_sessions ORDER BY roastDate DESC")
    suspend fun getAllSessionsWithReadingsOnce(): List<RoastWithReadings>

    @Query("SELECT * FROM temperature_readings WHERE roastSessionId = :sessionId ORDER BY timestampSeconds ASC")
    fun getReadingsForSession(sessionId: Long): Flow<List<TemperatureReadingEntity>>
}
