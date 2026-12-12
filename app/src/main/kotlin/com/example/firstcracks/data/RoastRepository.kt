package com.example.firstcracks.data

import com.example.firstcracks.data.local.RoastDao
import com.example.firstcracks.data.local.RoastSessionEntity
import com.example.firstcracks.data.local.RoastWithReadings
import com.example.firstcracks.data.local.TemperatureReadingEntity
import com.example.firstcracks.domain.roast.RoastLevels
import kotlinx.coroutines.flow.Flow

class RoastRepository(private val dao: RoastDao) {

    fun getAllSessions(): Flow<List<RoastSessionEntity>> = dao.getAllSessions()

    fun getSessionWithReadings(sessionId: Long): Flow<RoastWithReadings?> =
        dao.getSessionWithReadings(sessionId)

    suspend fun getSessionWithReadingsOnce(sessionId: Long): RoastWithReadings? =
        dao.getSessionWithReadingsOnce(sessionId)

    suspend fun getAllSessionsWithReadingsOnce(): List<RoastWithReadings> =
        dao.getAllSessionsWithReadingsOnce()

    fun getReadingsForSession(sessionId: Long): Flow<List<TemperatureReadingEntity>> =
        dao.getReadingsForSession(sessionId)

    suspend fun createSession(session: RoastSessionEntity): Long =
        dao.insertSession(session.withCurrentRoastLevel())

    suspend fun updateSession(session: RoastSessionEntity) =
        dao.updateSession(session.withCurrentRoastLevel())

    private fun RoastSessionEntity.withCurrentRoastLevel(): RoastSessionEntity =
        copy(roastLevel = RoastLevels.normalize(roastLevel))

    suspend fun updateReadings(readings: List<TemperatureReadingEntity>) =
        dao.updateReadings(readings)

    suspend fun deleteSession(session: RoastSessionEntity) =
        dao.deleteSession(session)

    suspend fun deleteReadingsByIds(ids: List<Long>) =
        dao.deleteReadingsByIds(ids)

    suspend fun addReading(reading: TemperatureReadingEntity) =
        dao.insertReading(reading)

    suspend fun addReadings(readings: List<TemperatureReadingEntity>) =
        dao.insertReadings(readings)
}
