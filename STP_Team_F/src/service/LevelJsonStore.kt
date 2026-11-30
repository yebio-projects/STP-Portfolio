package service

import dto.LevelDTO
import dto.toDTO
import dto.toDomain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import model.Level
import java.io.File
import java.time.LocalDateTime
import java.util.UUID

class LevelJsonStore(
    filePath: String? = defaultSavedLevelsFile().path,
    private val resourcePath: String? = null
) {
    // File-backed store for user saves. Null means this store is read-only and loads from resources.
    private val file = filePath?.let(::File)
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    /**
     * Input: A Level object to save.
     * Output: None.
     * Saves the level as a new save state and writes the full list to JSON.
     */
    fun saveLevel(level: Level) {
        val writableFile = file ?: error("This level store is read-only and cannot save levels.")
        level.setSavedAt(LocalDateTime.now().toString())
        level.setSaveStateId(UUID.randomUUID().toString())

        // Loads all saved levels and appends the current level as a new save state.
        val savedLevels = loadLevels() + level

        // Saves all Level objects and writes them into a JSON file.
        writeLevels(writableFile, savedLevels)
    }

    /**
     * Input: None.
     * Output: A list of saved Level objects.
     * Reads all saved levels from the JSON file and converts them from DTOs to domain objects.
     */
    fun loadLevels(): List<Level> {
        val levelData = when {
            file?.exists() == true -> file.readText()
            resourcePath != null -> readResource(resourcePath) ?: return emptyList()
            else -> return emptyList()
        }

        if (levelData.isBlank()) {
            return emptyList()
        }

        // Reads the JSON-file as a List<LevelDTO>.
        // Then converts every element into a Level object, yielding a List<Level>.
        return json.decodeFromString<List<LevelDTO>>(levelData)
            .map { levelDTO -> levelDTO.toDomain() }
    }

    /**
     * Input: A level ID.
     * Output: The matching Level object, or null if no saved level with that ID exists.
     * Searches the saved levels for the first level with the given ID.
     */
    fun loadLevelById(id: Int): Level? {
        return loadLevels().firstOrNull { level -> level.getId() == id }
    }

    /**
     * Input: A save-state ID.
     * Output: The matching Level object, or null if no save-state with that ID exists.
     */
    fun loadLevelBySaveStateId(saveStateId: String): Level? {
        return loadLevels().firstOrNull { level -> level.getSaveStateId() == saveStateId }
    }

    /**
     * Input: The complete list of Level objects that should be stored.
     * Output: None.
     * Converts the levels to DTOs and writes them to the JSON file.
     */
    private fun writeLevels(file: File, levels: List<Level>) {
        // Creates the parent folder from filePath, such as "saves", if it does not exist.
        file.parentFile?.mkdirs()
        // Converts all Level objects to Level DTOs.
        val levelDTOs = levels.map { level -> level.toDTO() }
        // Writes all the Level DTOs into a JSON file.
        file.writeText(json.encodeToString(levelDTOs))
    }

    private fun readResource(resourcePath: String): String? {
        val candidates = listOf(resourcePath, "resources/$resourcePath")

        for (candidate in candidates) {
            LevelJsonStore::class.java.classLoader.getResourceAsStream(candidate)?.use { input ->
                return input.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }

            val fileCandidate = File(candidate)
            if (fileCandidate.exists()) {
                return fileCandidate.readText()
            }
        }

        return null
    }

    companion object {
        private const val SAVE_ROOT_DIRECTORY = ".stp-team-f"
        private const val SAVE_SUBDIRECTORY = "levels"
        private const val SAVE_FILE_NAME = "savedLevels.json"

        fun bundled(resourcePath: String): LevelJsonStore = LevelJsonStore(
            filePath = null,
            resourcePath = resourcePath
        )

        fun defaultSavedLevelsFile(): File {
            val userHome = System.getProperty("user.home") ?: error("user.home is not set")
            return File(
                File(File(userHome, SAVE_ROOT_DIRECTORY), SAVE_SUBDIRECTORY),
                SAVE_FILE_NAME
            )
        }

        fun userDataStore(filePath: String? = null): LevelJsonStore = LevelJsonStore(
            filePath = filePath ?: defaultSavedLevelsFile().path
        )
    }
}
