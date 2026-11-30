package service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import model.Level
import utils.Constants
import utils.PerformanceLog

object LevelLoading {
    suspend fun playableLevels(): List<Level> = PerformanceLog.measureSuspend("LevelLoading.playableLevels") {
        withContext(Dispatchers.IO) {
            Constants.playableLevels.loadLevels()
        }
    }

    suspend fun savedLevels(): List<Level> = PerformanceLog.measureSuspend("LevelLoading.savedLevels") {
        withContext(Dispatchers.IO) {
            Constants.savedLevels.loadLevels()
        }
    }

    suspend fun playableLevelById(id: Int): Level? = PerformanceLog.measureSuspend("LevelLoading.playableLevelById") {
        withContext(Dispatchers.IO) {
            Constants.playableLevels.loadLevelById(id)
        }
    }

    suspend fun savedLevelById(id: Int): Level? = PerformanceLog.measureSuspend("LevelLoading.savedLevelById") {
        withContext(Dispatchers.IO) {
            Constants.savedLevels.loadLevelById(id)
        }
    }

    suspend fun savedLevelBySaveStateId(saveStateId: String): Level? =
        PerformanceLog.measureSuspend("LevelLoading.savedLevelBySaveStateId") {
            withContext(Dispatchers.IO) {
                Constants.savedLevels.loadLevelBySaveStateId(saveStateId)
            }
    }

    suspend fun saveLevel(level: Level) = PerformanceLog.measureSuspend("LevelLoading.saveLevel") {
        withContext(Dispatchers.IO) {
            Constants.savedLevels.saveLevel(level)
        }
    }
}
