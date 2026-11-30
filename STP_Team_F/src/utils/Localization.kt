package utils

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.String

enum class AppLanguage {
    GERMAN,
    ENGLISH
}

object Strings {
    var currentLanguage: AppLanguage = AppLanguage.GERMAN

    private data class Bundle(
        // Server Connect
        val establishConnection: String,
        val connect: String,
        val playOffline: String,
        val serverConnectionLostTitle: String,
        val serverConnectionLostMessage: String,
        val serverConnectionReconnect: String,
        val serverConnectionNewConnection: String,
        val serverConnectionContinueOffline: String,
        val serverConnectionReconnectFailed: String,
        val serverConnectionNewConnectionFailed: String,
        val serverConnectionTimeoutTitle: String,
        val serverConnectionTimeoutMessage: String,

        // Online Connection
        val onlineSelectionTitle: String,
        val onlineJoin: String,
        val onlineCreate: String,
        val onlineColumns: String,
        val onlineRows: String,
        val onlineInvalidWorldSizeTitle: String,
        val onlineInvalidWorldSizeMessage: String,
        val onlineCreateFailedTitle: String,
        val onlineCreateFailedMessage: String,
        val onlineCreatedWorldPrefix: String,
        val onlineWorldsLoadFailedTitle: String,
        val onlineServerErrorFallback: String,
        val onlineWorldLabel: String,
        val onlineNoWorld: String,
        val onlineNoWorldsAvailable: String,
        val onlineFieldsLoadFailed: String,
        val onlineContinue: String,
        val onlineNoFreeField: String,
        val onlineFieldsRefreshFailedTitle: String,
        val onlineFieldOccupiedInline: String,
        val onlineWebSocketFailedTitle: String,
        val onlineFieldConnectFailedMessage: String,
        val onlineCancel: String,
        val onlineFieldSwitchFailedTitle: String,
        val ok: String,

        // Settings
        val colorBlindMode: String,
        val weather: String,
        val weatherSun: String,
        val weatherRain: String,
        val weatherSnow: String,
        val language: String,
        val languageGerman: String,
        val languageEnglish: String,
        val simulationSpeed: String,
        val darkMode: String,
        val cameraDetectionSpeed: String,
        val charucoCalibration: String,
        val connectionSetup: String,
        val settingsCurrentWorld: String,
        val settingsNoCurrentWorld: String,
        val settingsChangeWorldField: String,
        val settingsConnectOnline: String,
        val settingsOnlineConnectFailedTitle: String,
        val settingsOnlineConnectFailedMessage: String,
        val retry: String,
        val tableOccupiedError: String,
        val close: String,
        val openCharucoCalibration: String,
        val runCharucoCalibration: String,
        val charucoCalibrationContinue: String,
        val charucoCalibrationBack: String,
        val charucoCalibrationReady: String,
        val charucoCalibrationFailed: String,
        val enable: String,
        val disable: String,

        // Navigation
        val backToLevel: String,
        val backToSavedLevels: String,
        val backToOverview: String,
        val backToSimulation: String,
        val previousPage: String,
        val nextPage: String,
        val savedLevels: String,

        // LevelSaved
        val unknownSavedDate: String,
        val savedLevelNotificationRow1: String,
        val savedLevelNotificationRow2: String,
        val savedLevelNotificationRow3: String,
        val levelPrefix: String,

        // Results
        val simulationSuccessful: String,
        val simulationFailed: String,
        val vehiclesSpawned: String,
        val totalVehicles: String,
        val arrivedVehicles: String,
        val averageSpeed: String,
        val simulationDuration: String,
        val seconds: String,
        val run: String,
        val congestion: String,
        val deadlock: String,
        val yes: String,
        val no: String,
        val error: String,
        val sourceBlocked: String,
        val deadlockExplanation: String,
        val unknownError: String,

        // RoadView
        val startSimulation: String,
        val startStaticDetection: String,
        val startCameraDetection: String,
        val roadDetectionRunning: String,
        val noRoadNetworkLoaded: String,
        val sourceSinkMismatch: String,
        val unreachableEndpoints: String,
        val save: String,
        val simulationAlreadyRunning: String,
        val roadViewUnconnectedSource: String,
        val roadViewUnconnectedSink: String,
        val roadViewOpenRoad: String,
        val roadViewInvalidSourcePosition: String,
        val roadViewInvalidSinkPosition: String,
        val roadViewInvalidTransitionPosition: String,

        // SourceConfig
        val sourceConfigAcceleration: String,
        val sourceConfigMaxSpeed: String,
        val sourceConfigStartSpeed: String,
        val sourceConfigSpawnInterval: String,
        val sourceConfigSecondsUnit: String,

        // SaveFormat
        val savedAtPattern: String,
        val levelDescriptions: Map<Int, String>,
    )

    private val german = Bundle(
        // Server Connect
        establishConnection = "Verbindung zum Server aufbauen?",
        connect = "Verbinden",
        playOffline = "Offline spielen",
        serverConnectionLostTitle = "Verbindung verloren",
        serverConnectionLostMessage = "Die Verbindung zum Server wurde unterbrochen.",
        serverConnectionReconnect = "Erneut verbinden",
        serverConnectionNewConnection = "Neue Verbindung",
        serverConnectionContinueOffline = "Offline fortfahren",
        serverConnectionReconnectFailed = "Erneutes Verbinden fehlgeschlagen.",
        serverConnectionNewConnectionFailed = "Neue Verbindung fehlgeschlagen.",
        serverConnectionTimeoutTitle = "Verbindung abgelaufen",
        serverConnectionTimeoutMessage = "Der Server hat die Verbindung nicht rechtzeitig bestaetigt.",

        // Online Connection
        onlineSelectionTitle = "Online-Auswahl",
        onlineJoin = "Beitreten",
        onlineCreate = "Erstellen",
        onlineColumns = "Spalten",
        onlineRows = "Zeilen",
        onlineInvalidWorldSizeTitle = "Ungueltige Weltgroesse",
        onlineInvalidWorldSizeMessage = "columns und rows muessen zwischen 2 und 10 liegen.",
        onlineCreateFailedTitle = "Erstellen fehlgeschlagen",
        onlineCreateFailedMessage = "Welt konnte nicht erstellt werden.",
        onlineCreatedWorldPrefix = "Neue Welt: ",
        onlineWorldsLoadFailedTitle = "Welten konnten nicht geladen werden",
        onlineServerErrorFallback = "Serverfehler",
        onlineWorldLabel = "Welt",
        onlineNoWorld = "Keine Welt",
        onlineNoWorldsAvailable = "Keine Welten verfuegbar",
        onlineFieldsLoadFailed = "Felder konnten nicht geladen werden",
        onlineContinue = "Weiter",
        onlineNoFreeField = "Kein freies Feld verfuegbar",
        onlineFieldsRefreshFailedTitle = "Felder konnten nicht aktualisiert werden",
        onlineFieldOccupiedInline = "Feld ist inzwischen belegt",
        onlineWebSocketFailedTitle = "WebSocket-Verbindung fehlgeschlagen",
        onlineFieldConnectFailedMessage = "FIELD_CONNECT fehlgeschlagen",
        onlineCancel = "Abbrechen",
        onlineFieldSwitchFailedTitle = "Feldwechsel fehlgeschlagen",
        ok = "OK",

        // Settings
        colorBlindMode = "Farbenblind Modus",
        weather = "Wetterlage",
        weatherSun = "Sonne",
        weatherRain = "Regen",
        weatherSnow = "Schnee",
        language = "Sprache",
        languageGerman = "Deutsch",
        languageEnglish = "Englisch",
        simulationSpeed = "Simulationsgeschwindigkeit",
        darkMode = "Dunkler Modus",
        cameraDetectionSpeed = "Kamera Erfassung",
        charucoCalibration = "ChArUco Kalibrierung",
        connectionSetup = "Verbindungsaufbau",
        settingsCurrentWorld = "Aktuelle Welt",
        settingsNoCurrentWorld = "Keine Welt",
        settingsChangeWorldField = "Welt / Feld wechseln",
        settingsConnectOnline = "Online verbinden",
        settingsOnlineConnectFailedTitle = "Online-Verbindung fehlgeschlagen",
        settingsOnlineConnectFailedMessage = "Der Server ist nicht erreichbar. Das Offline-Spiel bleibt aktiv.",
        retry = "Erneut versuchen",
        tableOccupiedError = "Tisch ist bereits besetzt",
        close = "Schließen",
        openCharucoCalibration = "Kalibrieren",
        runCharucoCalibration = "Rahmen erfassen",
        charucoCalibrationContinue = "Weiter",
        charucoCalibrationBack = "Zurück",
        charucoCalibrationReady = "Kalibrierung gespeichert",
        charucoCalibrationFailed = "Kalibrierung fehlgeschlagen",
        enable = "Anschalten",
        disable = "Ausschalten",

        // Navigation
        backToLevel = "Zurück zum Level",
        backToSavedLevels = "Gespeicherte Level",
        backToOverview = "Zur Übersicht",
        backToSimulation = "Zurück zur Simulation",
        previousPage = "Vorherige Seite",
        nextPage = "Nächste Seite",
        savedLevels = "Gespeicherte Level",

        // LevelSaved
        unknownSavedDate = "Unbekanntes Speicherdatum",
        savedLevelNotificationRow1 = "Der Spielzustand wurde erfolgreich gespeichert.",
        savedLevelNotificationRow2 = "Du kannst jederzeit unter 'Gespeicherte Level' den Spielstand wiederherstellen",
        savedLevelNotificationRow3 = "und das Level zu Ende bringen.",
        levelPrefix = "Level ",

        // Results
        simulationSuccessful = "Simulation Erfolgreich!",
        simulationFailed = "Simulation Fehlgeschlagen :(",
        vehiclesSpawned = "Erzeugte Fahrzeuge:",
        totalVehicles = "Fahrzeuge gesamt:",
        arrivedVehicles = "Angekommene Fahrzeuge:",
        averageSpeed = "Ø Geschwindigkeit:",
        simulationDuration = "Simulationsdauer:",
        seconds = "Sekunden",
        run = "Lauf",
        congestion = "Verstopfung:",
        deadlock = "Verklemmung:",
        yes = "Ja",
        no = "Nein",
        error = "Fehler:",
        sourceBlocked = "Quelle blockiert",
        deadlockExplanation = "Verkehr blockiert (Verklemmung). Der Verkehr war zu lange im Stillstand.",
        unknownError = "Unbekannter Fehler",

        // RoadView
        startSimulation = "Starte Simulation",
        startStaticDetection = "Statische Erkennung",
        startCameraDetection = "Kamera Erfassung",
        roadDetectionRunning = "Erkennung läuft",
        noRoadNetworkLoaded = "Kein Graph geladen",
        sourceSinkMismatch = "Quelle oder Senke passt\nnicht zur Straße",
        unreachableEndpoints = "Manche Autos können ihre\nEndpunkte nicht erreichen",
        save = "Speichern",
        simulationAlreadyRunning = "Simulation läuft bereits. Klick blockiert.",
        roadViewUnconnectedSource = "Quelle ist nicht mit der Straße verbunden",
        roadViewUnconnectedSink = "Senke ist nicht mit der Straße verbunden",
        roadViewOpenRoad = "Straße ist offen",
        roadViewInvalidSourcePosition = "Quelle ist falsch positioniert",
        roadViewInvalidSinkPosition = "Senke ist falsch positioniert",
        roadViewInvalidTransitionPosition = "Ungültige Übergangsverbindung:\nZwei gleichgerichtete Übergänge sind verbunden",

        // SourceConfig
        sourceConfigAcceleration = "Beschleunigung",
        sourceConfigMaxSpeed = "Höchstgeschwindigkeit",
        sourceConfigStartSpeed = "Startgeschwindigkeit",
        sourceConfigSpawnInterval = "Zeitlicher Abstand",
        sourceConfigSecondsUnit = "sek.",

        // SaveFormat
        savedAtPattern = "dd.MM.yyyy 'um' HH:mm 'Uhr'",
        levelDescriptions = mapOf(
            0 to "Hier lernst du das Spiel kennen und machst dich mit den Funktionen vertraut.",
            1 to "Hier geht's richtig los! Mehr Autos, mehr Arbeit für dich!",
            2 to "Hier gibt es mehr Quellen, die gleichzeitig Autos produzieren.",
            3 to "Eine Quelle, zwei Senken, vier Farben",
            4 to "Warnsignal-Testlevel",
            5 to "Level 6",
            6 to "Level 7",
            7 to "Level 8",
            8 to "Level 9",
            9 to "Level 10"
        )
    )

    private val english = Bundle(
        // Server Connect
        establishConnection = "Connect to the Server?",
        connect = "Connect",
        playOffline = "Play offline",
        serverConnectionLostTitle = "Connection lost",
        serverConnectionLostMessage = "The connection to the server was interrupted.",
        serverConnectionReconnect = "Reconnect",
        serverConnectionNewConnection = "New connection",
        serverConnectionContinueOffline = "Continue offline",
        serverConnectionReconnectFailed = "Reconnect failed.",
        serverConnectionNewConnectionFailed = "New connection failed.",
        serverConnectionTimeoutTitle = "Connection timed out",
        serverConnectionTimeoutMessage = "The server did not acknowledge the connection in time.",

        // Online Connection
        onlineSelectionTitle = "Online selection",
        onlineJoin = "Join",
        onlineCreate = "Create",
        onlineColumns = "Columns",
        onlineRows = "Rows",
        onlineInvalidWorldSizeTitle = "Invalid world size",
        onlineInvalidWorldSizeMessage = "columns and rows must be between 2 and 10.",
        onlineCreateFailedTitle = "Create failed",
        onlineCreateFailedMessage = "World could not be created.",
        onlineCreatedWorldPrefix = "New world: ",
        onlineWorldsLoadFailedTitle = "Worlds could not be loaded",
        onlineServerErrorFallback = "Server error",
        onlineWorldLabel = "World",
        onlineNoWorld = "No world",
        onlineNoWorldsAvailable = "No worlds available",
        onlineFieldsLoadFailed = "Fields could not be loaded",
        onlineContinue = "Continue",
        onlineNoFreeField = "No free field available",
        onlineFieldsRefreshFailedTitle = "Fields could not be refreshed",
        onlineFieldOccupiedInline = "Field has been occupied",
        onlineWebSocketFailedTitle = "WebSocket connection failed",
        onlineFieldConnectFailedMessage = "FIELD_CONNECT failed",
        onlineCancel = "Cancel",
        onlineFieldSwitchFailedTitle = "Field switch failed",
        ok = "OK",

        // Settings
        colorBlindMode = "Colorblind mode",
        weather = "Weather",
        weatherSun = "Sun",
        weatherRain = "Rain",
        weatherSnow = "Snow",
        language = "Language",
        languageGerman = "German",
        languageEnglish = "English",
        simulationSpeed = "Simulation speed",
        darkMode = "Dark Mode",
        cameraDetectionSpeed = "Camera-Detection",
        charucoCalibration = "ChArUco calibration",
        connectionSetup = "Connection setup",
        settingsCurrentWorld = "Current world",
        settingsNoCurrentWorld = "No world",
        settingsChangeWorldField = "Change world / field",
        settingsConnectOnline = "Connect online",
        settingsOnlineConnectFailedTitle = "Online connection failed",
        settingsOnlineConnectFailedMessage = "The server is unavailable. Offline play remains active.",
        retry = "Retry",
        tableOccupiedError = "Table is already occupied",
        close = "Close",
        openCharucoCalibration = "Calibrate",
        runCharucoCalibration = "Capture frame",
        charucoCalibrationContinue = "Continue",
        charucoCalibrationBack = "Back",
        charucoCalibrationReady = "Calibration saved",
        charucoCalibrationFailed = "Calibration failed",
        enable = "Enable",
        disable = "Disable",

        // Navigation
        backToLevel = "Back to Level",
        backToSavedLevels = "To Saved Levels",
        backToOverview = "Back to Overview",
        backToSimulation = "Back to Simulation",
        previousPage = "Previous Page",
        nextPage = "Next Page",
        savedLevels = "Saved Levels",

        // LevelSaved
        unknownSavedDate = "Unknown save date",
        savedLevelNotificationRow1 = "The game state was saved successfully.",
        savedLevelNotificationRow2 = "You can restore the save anytime under 'Saved Levels'",
        savedLevelNotificationRow3 = "and finish the level.",
        levelPrefix = "Level ",

        // Results
        simulationSuccessful = "Simulation Successful!",
        simulationFailed = "Simulation Failed :(",
        vehiclesSpawned = "Vehicles spawned:",
        totalVehicles = "Total vehicles:",
        arrivedVehicles = "Arrived vehicles:",
        averageSpeed = "Avg. speed:",
        simulationDuration = "Simulation duration:",
        seconds = "seconds",
        run = "Run",
        congestion = "Congestion:",
        deadlock = "Deadlock:",
        yes = "Yes",
        no = "No",
        error = "Error:",
        sourceBlocked = "Source blocked",
        deadlockExplanation = "Traffic blocked (deadlock). Traffic was stopped for too long.",
        unknownError = "Unknown error",

        // RoadView
        startSimulation = "Start Simulation",
        startStaticDetection = "Static Detection",
        startCameraDetection = "Camera Detection",
        roadDetectionRunning = "Road detection is already running. Click blocked.",
        noRoadNetworkLoaded = "No road network loaded. Please run detection first.",
        sourceSinkMismatch = "Source or sink does not match\nthe road",
        unreachableEndpoints = "Some cars cannot reach their\ndestinations",
        save = "Save",
        simulationAlreadyRunning = "Simulation is already running. Click blocked.",
        roadViewUnconnectedSource = "Source is not connected to the road",
        roadViewUnconnectedSink = "Sink is not connected to the road",
        roadViewOpenRoad = "Road is open",
        roadViewInvalidSourcePosition = "Source is positioned incorrectly",
        roadViewInvalidSinkPosition = "Sink is positioned incorrectly",
        roadViewInvalidTransitionPosition = "Invalid transition connection:\nTwo same-direction transitions are connected",

        // SourceConfig
        sourceConfigAcceleration = "Acceleration",
        sourceConfigMaxSpeed = "Maximum speed",
        sourceConfigStartSpeed = "Starting speed",
        sourceConfigSpawnInterval = "Spawn interval",
        sourceConfigSecondsUnit = "sec.",

        // SaveFormat
        savedAtPattern = "MM/dd/yyyy 'at' HH:mm",
        levelDescriptions = mapOf(
            0 to "Here you learn the game and get familiar with its features.",
            1 to "This is where it really starts! More cars, more work for you!",
            2 to "Here there are more sources that produce cars at the same time.",
            3 to "One source, two sinks, four colors",
            4 to "Warning sign test level",
            5 to "Level 6",
            6 to "Level 7",
            7 to "Level 8",
            8 to "Level 9",
            9 to "Level 10"
        )
    )

    private val savedAtInputFormatters = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        DateTimeFormatter.ofPattern(german.savedAtPattern),
        DateTimeFormatter.ofPattern(english.savedAtPattern)
    )

    private val playableLevelDescriptions = mapOf(
        AppLanguage.GERMAN to mapOf(
            0 to "Eine Quelle, ein Ziel",
            1 to "Eine Quelle, zwei Ziele",
            2 to "Zwei Quellen, Kreuzung",
            3 to "Drei Farben, drei Ziele",
            4 to "Erste Bruecke",
            5 to "Vier Farben, Hub",
            6 to "Drei Quellen, vier Ziele",
            7 to "Zwei Routen sortieren",
            8 to "Komplexes Labyrinth",
            9 to "Finales Farbnetz"
        ),
        AppLanguage.ENGLISH to mapOf(
            0 to "One source, one sink",
            1 to "One source, two sinks",
            2 to "Two sources, crossing",
            3 to "Three colors, sinks",
            4 to "First bridge",
            5 to "Four color hub",
            6 to "Three sources, sinks",
            7 to "Sort two routes",
            8 to "Complex maze",
            9 to "Final color network"
        )
    )

    private val current: Bundle
        get() = when (currentLanguage) {
            AppLanguage.GERMAN -> german
            AppLanguage.ENGLISH -> english
        }

    // Server Connect
    val establishConnection: String get() = current.establishConnection
    val connect: String get() = current.connect
    val playOffline: String get() = current.playOffline
    val serverConnectionLostTitle: String get() = current.serverConnectionLostTitle
    val serverConnectionLostMessage: String get() = current.serverConnectionLostMessage
    val serverConnectionReconnect: String get() = current.serverConnectionReconnect
    val serverConnectionNewConnection: String get() = current.serverConnectionNewConnection
    val serverConnectionContinueOffline: String get() = current.serverConnectionContinueOffline
    val serverConnectionReconnectFailed: String get() = current.serverConnectionReconnectFailed
    val serverConnectionNewConnectionFailed: String get() = current.serverConnectionNewConnectionFailed
    val serverConnectionTimeoutTitle: String get() = current.serverConnectionTimeoutTitle
    val serverConnectionTimeoutMessage: String get() = current.serverConnectionTimeoutMessage

    // Online Connection
    val onlineSelectionTitle: String get() = current.onlineSelectionTitle
    val onlineJoin: String get() = current.onlineJoin
    val onlineCreate: String get() = current.onlineCreate
    val onlineColumns: String get() = current.onlineColumns
    val onlineRows: String get() = current.onlineRows
    val onlineInvalidWorldSizeTitle: String get() = current.onlineInvalidWorldSizeTitle
    val onlineInvalidWorldSizeMessage: String get() = current.onlineInvalidWorldSizeMessage
    val onlineCreateFailedTitle: String get() = current.onlineCreateFailedTitle
    val onlineCreateFailedMessage: String get() = current.onlineCreateFailedMessage
    val onlineWorldsLoadFailedTitle: String get() = current.onlineWorldsLoadFailedTitle
    val onlineServerErrorFallback: String get() = current.onlineServerErrorFallback
    val onlineWorldLabel: String get() = current.onlineWorldLabel
    val onlineNoWorld: String get() = current.onlineNoWorld
    val onlineNoWorldsAvailable: String get() = current.onlineNoWorldsAvailable
    val onlineFieldsLoadFailed: String get() = current.onlineFieldsLoadFailed
    val onlineContinue: String get() = current.onlineContinue
    val onlineNoFreeField: String get() = current.onlineNoFreeField
    val onlineFieldsRefreshFailedTitle: String get() = current.onlineFieldsRefreshFailedTitle
    val onlineFieldOccupiedInline: String get() = current.onlineFieldOccupiedInline
    val onlineWebSocketFailedTitle: String get() = current.onlineWebSocketFailedTitle
    val onlineFieldConnectFailedMessage: String get() = current.onlineFieldConnectFailedMessage
    val onlineCancel: String get() = current.onlineCancel
    val onlineFieldSwitchFailedTitle: String get() = current.onlineFieldSwitchFailedTitle
    val ok: String get() = current.ok

    // Settings
    val colorBlindMode: String get() = current.colorBlindMode
    val weather: String get() = current.weather
    val weatherSun: String get() = current.weatherSun
    val weatherRain: String get() = current.weatherRain
    val weatherSnow: String get() = current.weatherSnow
    val language: String get() = current.language
    val languageGerman: String get() = current.languageGerman
    val languageEnglish: String get() = current.languageEnglish
    val simulationSpeed: String get() = current.simulationSpeed
    val darkMode: String get() = current.darkMode
    val cameraDetectionSpeed: String get() = current.cameraDetectionSpeed
    val charucoCalibration: String get() = current.charucoCalibration
    val connectionSetup: String get() = current.connectionSetup
    val settingsCurrentWorld: String get() = current.settingsCurrentWorld
    val settingsNoCurrentWorld: String get() = current.settingsNoCurrentWorld
    val settingsChangeWorldField: String get() = current.settingsChangeWorldField
    val settingsConnectOnline: String get() = current.settingsConnectOnline
    val settingsOnlineConnectFailedTitle: String get() = current.settingsOnlineConnectFailedTitle
    val settingsOnlineConnectFailedMessage: String get() = current.settingsOnlineConnectFailedMessage
    val retry: String get() = current.retry
    val tableOccupiedError: String get() = current.tableOccupiedError
    val close: String get() = current.close
    val openCharucoCalibration: String get() = current.openCharucoCalibration
    val runCharucoCalibration: String get() = current.runCharucoCalibration
    val charucoCalibrationContinue: String get() = current.charucoCalibrationContinue
    val charucoCalibrationBack: String get() = current.charucoCalibrationBack
    val charucoCalibrationReady: String get() = current.charucoCalibrationReady
    val charucoCalibrationFailed: String get() = current.charucoCalibrationFailed
    val enable: String get() = current.enable
    val disable: String get() = current.disable

    // Navigation
    val backToLevel: String get() = current.backToLevel
    val backToSavedLevels: String get() = current.backToSavedLevels
    val backToOverview: String get() = current.backToOverview
    val backToSimulation: String get() = current.backToSimulation
    val previousPage: String get() = current.previousPage
    val nextPage: String get() = current.nextPage
    val savedLevels: String get() = current.savedLevels

    // LevelSaved
    val unknownSavedDate: String get() = current.unknownSavedDate
    val savedLevelNotificationRow1: String get() = current.savedLevelNotificationRow1
    val savedLevelNotificationRow2: String get() = current.savedLevelNotificationRow2
    val savedLevelNotificationRow3: String get() = current.savedLevelNotificationRow3

    // Results
    val simulationSuccessful: String get() = current.simulationSuccessful
    val simulationFailed: String get() = current.simulationFailed
    val vehiclesSpawned: String get() = current.vehiclesSpawned
    val totalVehicles: String get() = current.totalVehicles
    val arrivedVehicles: String get() = current.arrivedVehicles
    val averageSpeed: String get() = current.averageSpeed
    val simulationDuration: String get() = current.simulationDuration
    val seconds: String get() = current.seconds
    val run: String get() = current.run
    val congestion: String get() = current.congestion
    val deadlock: String get() = current.deadlock
    val yes: String get() = current.yes
    val no: String get() = current.no
    val error: String get() = current.error
    val sourceBlocked: String get() = current.sourceBlocked
    val deadlockExplanation: String get() = current.deadlockExplanation
    val unknownError: String get() = current.unknownError

    // RoadView
    val startSimulation: String get() = current.startSimulation
    val startStaticDetection: String get() = current.startStaticDetection
    val startCameraDetection: String get() = current.startCameraDetection
    val roadDetectionRunning: String get() = current.roadDetectionRunning
    val noRoadNetworkLoaded: String get() = current.noRoadNetworkLoaded
    val unreachableEndpoints: String get() = current.unreachableEndpoints
    val save: String get() = current.save
    val simulationAlreadyRunning: String get() = current.simulationAlreadyRunning
    val roadViewUnconnectedSource: String get() = current.roadViewUnconnectedSource
    val roadViewUnconnectedSink: String get() = current.roadViewUnconnectedSink
    val roadViewOpenRoad: String get() = current.roadViewOpenRoad
    val roadViewInvalidSourcePosition: String get() = current.roadViewInvalidSourcePosition
    val roadViewInvalidSinkPosition: String get() = current.roadViewInvalidSinkPosition
    val roadViewInvalidTransitionConnection: String get() = current.roadViewInvalidTransitionPosition

    // SourceConfig
    val sourceConfigAcceleration: String get() = current.sourceConfigAcceleration
    val sourceConfigMaxSpeed: String get() = current.sourceConfigMaxSpeed
    val sourceConfigStartSpeed: String get() = current.sourceConfigStartSpeed
    val sourceConfigSpawnInterval: String get() = current.sourceConfigSpawnInterval
    val sourceConfigSecondsUnit: String get() = current.sourceConfigSecondsUnit

    fun onlineCreatedWorldTitle(worldId: String): String {
        return "${current.onlineCreatedWorldPrefix}$worldId"
    }

    fun levelLabel(levelId: Int): String {
        return "${current.levelPrefix}${levelId + 1}"
    }

    fun levelDescription(levelId: Int, fallback: String): String {
        return playableLevelDescriptions[currentLanguage]?.get(levelId)
            ?: current.levelDescriptions[levelId]
            ?: fallback
    }

    fun formatSavedAt(rawValue: String?): String {
        if (rawValue.isNullOrBlank()) {
            return unknownSavedDate
        }

        val parsed = savedAtInputFormatters.firstNotNullOfOrNull { formatter ->
            runCatching { LocalDateTime.parse(rawValue, formatter) }.getOrNull()
        } ?: return rawValue

        return parsed.format(DateTimeFormatter.ofPattern(current.savedAtPattern))
    }

    fun booleanLabel(value: Boolean): String {
        return if (value) yes else no
    }
}
