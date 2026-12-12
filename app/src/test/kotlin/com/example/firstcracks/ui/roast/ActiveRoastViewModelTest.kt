package com.example.firstcracks.ui.roast

import com.example.firstcracks.data.RoastRepository
import com.example.firstcracks.data.TemperatureUnit
import com.example.firstcracks.data.local.RoastDao
import com.example.firstcracks.data.local.RoastSessionEntity
import com.example.firstcracks.data.local.RoastWithReadings
import com.example.firstcracks.data.local.TemperatureReadingEntity
import com.example.firstcracks.domain.roast.RoastPlan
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
        assertFalse(afterTurningPoint.recordings.first().isFirstCrack)
        assertNull(afterTurningPoint.errorMessage)

        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTempInput("300")
        viewModel.updateMarkNextReadingAsFirstCrack(true)
        viewModel.recordTemperature()
        assertEquals(2, viewModel.uiState.value.recordings.size)
        assertTrue(viewModel.uiState.value.hasFirstCrack)
        assertTrue(viewModel.uiState.value.recordings.last().isFirstCrack)
        assertEquals(300.0, viewModel.uiState.value.firstCrackEntry?.temperatureF ?: 0.0, 0.001)
        assertFalse(viewModel.uiState.value.markNextReadingAsFirstCrack)

        advanceTimeBy(1_000)
        runCurrent()
        viewModel.finishRoast("420")
        assertEquals(RoastStage.FINISHING, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.isRunning)
        assertEquals(3, viewModel.uiState.value.recordings.size)
        assertEquals(420.0, viewModel.uiState.value.recordings.last().temperatureF, 0.001)

        viewModel.updatePostBatchWeight("850")
        viewModel.updateNotes("First crack logged")
        viewModel.updateRoastLevel("Dark")
        viewModel.saveRoast()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.savedSessionId)
        assertEquals(1, dao.sessions.size)

        val session = dao.sessions.single()
        assertEquals("Test Bean", session.beanName)
        assertEquals(400.0, session.chargeTempF ?: 0.0, 0.001)
        assertNull(session.firstCrackSeconds)
        assertNull(session.firstCrackTempF)
        assertEquals(1000.0, session.preBatchWeightG ?: 0.0, 0.001)
        assertEquals(850.0, session.postBatchWeightG ?: 0.0, 0.001)
        assertEquals("Full City+", session.roastLevel)
        assertEquals("First crack logged", session.notes)
        assertEquals(3, dao.readings.size)
        assertTrue(dao.readings.all { it.roastSessionId == session.id })
        assertEquals(1, dao.readings.count { it.isFirstCrack })
        val fcReading = dao.readings.first { it.isFirstCrack }
        assertEquals(300.0, fcReading.temperatureF, 0.001)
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

    @Test
    fun `save persists parsed targets in fahrenheit and seconds`() = runTest(dispatcher) {
        val dao = FakeRoastDao()
        val viewModel = ActiveRoastViewModel(RoastRepository(dao))

        viewModel.updateBeanName("Target Bean")
        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.updateTargetCurveExponent(2.05)
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()
        viewModel.finishRoast("430")
        viewModel.saveRoast()
        advanceUntilIdle()

        val session = dao.sessions.single()
        assertEquals(600, session.targetDurationSeconds)
        assertEquals(430.0, session.targetDropTempF ?: 0.0, 0.001)
        assertEquals(2.05, session.targetCurveExponent, 0.001)
    }

    @Test
    fun `curve exponent is clamped and saved`() = runTest(dispatcher) {
        val dao = FakeRoastDao()
        val viewModel = ActiveRoastViewModel(RoastRepository(dao))

        viewModel.updateBeanName("Steep Bean")
        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.updateTargetCurveExponent(9.0)
        assertEquals(2.2, viewModel.uiState.value.targetCurveExponent, 0.001)

        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()
        viewModel.finishRoast("430")
        viewModel.saveRoast()
        advanceUntilIdle()

        assertEquals(2.2, dao.sessions.single().targetCurveExponent, 0.001)
    }

    @Test
    fun `save converts celsius targets and stores invalid targets as null`() = runTest(dispatcher) {
        val dao = FakeRoastDao()
        val viewModel = ActiveRoastViewModel(RoastRepository(dao))

        viewModel.setTemperatureUnit(TemperatureUnit.CELSIUS)
        viewModel.updateBeanName("Celsius Bean")
        viewModel.updateTargetTime("8:30")
        viewModel.updateTargetTemp("220") // 428F
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("100")
        viewModel.markTurningPoint()
        viewModel.finishRoast("220")
        viewModel.saveRoast()
        advanceUntilIdle()

        val cSession = dao.sessions.single()
        assertEquals(510, cSession.targetDurationSeconds)
        assertEquals(428.0, cSession.targetDropTempF ?: 0.0, 0.01)

        val dao2 = FakeRoastDao()
        val vm2 = ActiveRoastViewModel(RoastRepository(dao2))
        vm2.updateBeanName("No Targets")
        vm2.updateTargetTime("bad")
        vm2.updateTargetTemp("")
        vm2.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        vm2.updateTurningPointTemp("200")
        vm2.markTurningPoint()
        vm2.finishRoast("430")
        vm2.saveRoast()
        advanceUntilIdle()

        val session2 = dao2.sessions.single()
        assertNull(session2.targetDurationSeconds)
        assertNull(session2.targetDropTempF)
    }

    @Test
    fun `plan feedback updates on recordings and is absent without targets`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))

        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()

        val tpFeedback = viewModel.uiState.value.roastFeedback
        assertNotNull(tpFeedback)
        assertNull(tpFeedback!!.actualRorFPerMin)
        assertEquals(RoastPlan.PlanStatus.INSUFFICIENT_DATA, tpFeedback.status)
        assertFalse(tpFeedback.withinTolerance)
        assertEquals(0.0, tpFeedback.tempDeltaF, 0.5)

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("280")
        viewModel.recordTemperature()
        val recFeedback = viewModel.uiState.value.roastFeedback
        assertNotNull(recFeedback)
        assertNotNull(recFeedback!!.actualRorFPerMin)
        assertTrue(recFeedback.actualRorFPerMin!! > 0.0)

        viewModel.updateTargetCurveExponent(2.2)
        val steepFeedback = viewModel.uiState.value.roastFeedback
        assertNotNull(steepFeedback)
        assertTrue(steepFeedback!!.tempDeltaF < recFeedback.tempDeltaF)

        viewModel.finishRoast("430")
        assertNotNull(viewModel.uiState.value.roastFeedback)

        val noTargetVm = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))
        noTargetVm.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        noTargetVm.updateTurningPointTemp("200")
        noTargetVm.markTurningPoint()
        assertNull(noTargetVm.uiState.value.roastFeedback)
        noTargetVm.pauseTimer()
    }

    @Test
    fun `changing plan tolerance recomputes feedback`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))

        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()
        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("270")
        viewModel.recordTemperature()

        val initial = viewModel.uiState.value.roastFeedback
        assertNotNull(initial)
        assertFalse(initial!!.tempWithinTolerance)

        viewModel.setPlanTolerancePercent(2f)
        val tight = viewModel.uiState.value.roastFeedback
        assertNotNull(tight)
        assertEquals(initial.tempDeltaF, tight!!.tempDeltaF, 1e-6)
        assertEquals(initial.actualRorFPerMin!!, tight.actualRorFPerMin!!, 1e-6)
        assertFalse(tight.tempWithinTolerance)

        viewModel.setPlanTolerancePercent(15f)
        val loose = viewModel.uiState.value.roastFeedback
        assertNotNull(loose)
        assertEquals(initial.tempDeltaF, loose!!.tempDeltaF, 1e-6)
        assertTrue(loose.tempWithinTolerance)
        // ROR is still well above plan, so a wider temp band must not report On plan.
        assertFalse(loose.rorWithinTolerance)
        assertEquals(RoastPlan.PlanStatus.ROR_HIGH, loose.status)
        assertFalse(loose.withinTolerance)
        viewModel.pauseTimer()
    }

    @Test
    fun `smoothed ror uses the last three readings`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))
        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("300")
        viewModel.recordTemperature()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("340")
        viewModel.recordTemperature()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("360")
        viewModel.recordTemperature()

        val feedback = viewModel.uiState.value.roastFeedback
        assertNotNull(feedback)
        // Last three readings span 120s and rise 60°F => 30°F/min.
        assertEquals(30.0, feedback!!.actualRorFPerMin!!, 1e-6)
        viewModel.pauseTimer()
    }

    @Test
    fun `smoothed ror falls back to the last interval with two readings`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))
        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.updateTempInput("260")
        viewModel.recordTemperature()

        val feedback = viewModel.uiState.value.roastFeedback
        assertNotNull(feedback)
        assertEquals(60.0, feedback!!.actualRorFPerMin!!, 1e-6)
        viewModel.pauseTimer()
    }

    @Test
    fun `duplicate timestamps do not produce an invalid ror`() = runTest(dispatcher) {
        val viewModel = ActiveRoastViewModel(RoastRepository(FakeRoastDao()))
        viewModel.updateTargetTime("10:00")
        viewModel.updateTargetTemp("430")
        viewModel.startTimer()
        advanceTimeBy(1_000)
        runCurrent()
        viewModel.updateTurningPointTemp("200")
        viewModel.markTurningPoint()

        viewModel.updateTempInput("220")
        viewModel.recordTemperature()
        viewModel.updateTempInput("240")
        viewModel.recordTemperature()

        val feedback = viewModel.uiState.value.roastFeedback
        assertNotNull(feedback)
        assertNull(feedback!!.actualRorFPerMin)
        assertEquals(RoastPlan.PlanStatus.INSUFFICIENT_DATA, feedback.status)
        viewModel.pauseTimer()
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

    override suspend fun updateReadings(readings: List<TemperatureReadingEntity>) {
        readings.forEach { updated ->
            val index = this.readings.indexOfFirst { it.id == updated.id }
            if (index >= 0) this.readings[index] = updated
        }
    }

    override suspend fun deleteSession(session: RoastSessionEntity) {
        sessions.removeAll { it.id == session.id }
    }

    override suspend fun deleteReadingsByIds(ids: List<Long>) {
        readings.removeAll { it.id in ids.toSet() }
    }

    override fun getAllSessions(): Flow<List<RoastSessionEntity>> = flowOf(sessions.toList())

    override fun getSessionWithReadings(sessionId: Long): Flow<RoastWithReadings?> = flowOf(null)

    override suspend fun getSessionWithReadingsOnce(sessionId: Long): RoastWithReadings? = null

    override suspend fun getAllSessionsWithReadingsOnce(): List<RoastWithReadings> =
        sessions.map { session ->
            RoastWithReadings(
                session = session,
                readings = readings.filter { it.roastSessionId == session.id }
            )
        }

    override fun getReadingsForSession(sessionId: Long): Flow<List<TemperatureReadingEntity>> =
        flowOf(readings.filter { it.roastSessionId == sessionId })
}
