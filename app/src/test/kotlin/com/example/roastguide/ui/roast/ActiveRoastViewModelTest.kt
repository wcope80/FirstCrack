package com.example.roastguide.ui.roast

import com.example.roastguide.data.RoastRepository
import com.example.roastguide.data.local.RoastDao
import com.example.roastguide.data.local.RoastSessionEntity
import com.example.roastguide.data.local.RoastWithReadings
import com.example.roastguide.data.local.TemperatureReadingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveRoastViewModelTest {

    private lateinit var dispatcher: TestDispatcher

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `full roast flow saves turning point and periodic readings`() = runTest(dispatcher) {
        val dao = FakeRoastDao()
        val viewModel = ActiveRoastViewModel(RoastRepository(dao))

        assertEquals(RoastStage.SETUP, viewModel.uiState.value.stage)

        viewModel.updateBeanName("Test Bean")
        viewModel.updatePreBatchWeight("1000")
        viewModel.updateChargeTemp("400")
        viewModel.startTimer()

        assertEquals(RoastStage.ROASTING, viewModel.uiState.value.stage)
        assertTrue(viewModel.uiState.value.isRunning)

        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(viewModel.uiState.value.elapsedSeconds >= 1)

        viewModel.updateTurningPointTemp("150")
        viewModel.markTurningPoint()
        val afterTurningPoint = viewModel.uiState.value
        assertEquals(1, afterTurningPoint.recordings.size)
        assertEquals(150.0, afterTurningPoint.recordings.first().temperatureF, 0.001)
        assertNull(afterTurningPoint.errorMessage)

        viewModel.updateFirstCrackTemp("390")
        viewModel.markFirstCrack()
        assertNotNull(viewModel.uiState.value.firstCrackSeconds)

        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTempInput("300")
        viewModel.recordTemperature()
        assertEquals(2, viewModel.uiState.value.recordings.size)

        advanceTimeBy(1_000)
        runCurrent()
        viewModel.finishRoast("420")
        assertEquals(RoastStage.FINISHING, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.isRunning)
        assertEquals(3, viewModel.uiState.value.recordings.size)
        assertEquals(420.0, viewModel.uiState.value.recordings.last().temperatureF, 0.001)

        viewModel.updatePostBatchWeight("850")
        viewModel.updateNotes("First crack at 1s")
        viewModel.updateRoastLevel("Dark")
        viewModel.saveRoast()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.savedSessionId)
        assertEquals(1, dao.sessions.size)

        val session = dao.sessions.single()
        assertEquals("Test Bean", session.beanName)
        assertEquals(400.0, session.chargeTempF ?: 0.0, 0.001)
        assertEquals(390.0, session.firstCrackTempF ?: 0.0, 0.001)
        assertEquals(1000.0, session.preBatchWeightG ?: 0.0, 0.001)
        assertEquals(850.0, session.postBatchWeightG ?: 0.0, 0.001)
        assertEquals("Dark", session.roastLevel)
        assertEquals("First crack at 1s", session.notes)
        assertEquals(3, dao.readings.size)
        assertTrue(dao.readings.all { it.roastSessionId == session.id })
        assertEquals(420.0, dao.readings.last().temperatureF, 0.001)
        assertTrue(dao.readings.first().timestampSeconds < dao.readings.last().timestampSeconds)
    }

    @Test
    fun `temperature cannot be logged before the turning point`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))

        viewModel.startTimer()
        advanceTimeBy(1_500)
        runCurrent()

        viewModel.updateTempInput("300")
        viewModel.recordTemperature()

        assertEquals(0, viewModel.uiState.value.recordings.size)
        assertEquals("Mark the turning point first", viewModel.uiState.value.errorMessage)

        viewModel.pauseTimer()
    }

    @Test
    fun `back to roasting preserves the roast`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))

        viewModel.startTimer()
        advanceTimeBy(1_500)
        runCurrent()
        viewModel.updateTurningPointTemp("150")
        viewModel.markTurningPoint()

        viewModel.finishRoast("410")
        assertEquals(RoastStage.FINISHING, viewModel.uiState.value.stage)

        viewModel.backToRoasting()
        assertEquals(RoastStage.ROASTING, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.isRunning)
        assertEquals(2, viewModel.uiState.value.recordings.size)
        assertEquals(410.0, viewModel.uiState.value.recordings.last().temperatureF, 0.001)
    }

    @Test
    fun `reset clears the staged roast`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))

        viewModel.startTimer()
        advanceTimeBy(1_500)
        runCurrent()
        viewModel.updateTurningPointTemp("150")
        viewModel.markTurningPoint()

        viewModel.resetRoast()

        val state = viewModel.uiState.value
        assertEquals(RoastStage.SETUP, state.stage)
        assertEquals(0, state.elapsedSeconds)
        assertTrue(state.recordings.isEmpty())
        assertFalse(state.isRunning)
    }
}

private class FakeRoastDao : RoastDao {

    val sessions = mutableListOf<RoastSessionEntity>()
    val readings = mutableListOf<TemperatureReadingEntity>()
    private var nextSessionId = 1L

    override suspend fun insertSession(session: RoastSessionEntity): Long {
        val id = nextSessionId++
        sessions += session.copy(id = id)
        return id
    }

    override suspend fun insertReading(reading: TemperatureReadingEntity) {
        readings += reading
    }

    override suspend fun insertReadings(readings: List<TemperatureReadingEntity>) {
        this.readings += readings
    }

    override suspend fun updateSession(session: RoastSessionEntity) {
        val index = sessions.indexOfFirst { it.id == session.id }
        if (index >= 0) sessions[index] = session
    }

    override suspend fun deleteSession(session: RoastSessionEntity) {
        sessions.removeAll { it.id == session.id }
    }

    override fun getAllSessions(): Flow<List<RoastSessionEntity>> = flowOf(sessions.toList())

    override fun getSessionWithReadings(sessionId: Long): Flow<RoastWithReadings?> = flowOf(null)

    override suspend fun getSessionWithReadingsOnce(sessionId: Long): RoastWithReadings? = null

    override fun getReadingsForSession(sessionId: Long): Flow<List<TemperatureReadingEntity>> =
        flowOf(readings.filter { it.roastSessionId == sessionId })
}
