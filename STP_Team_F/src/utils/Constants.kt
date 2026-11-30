package utils

import service.LevelJsonStore
import org.bytedeco.opencv.opencv_core.Scalar

enum class ProjectionInputMode {
    ARUCO,
    FINGER_TOUCH
}

object Constants {
    var soundEffectsEnabled = false

    // routing penalties and deadlock detection
    const val OCCUPIED_EDGE_WEIGHT = 9999.0
    const val DEADLOCK_THRESHOLD_SECONDS = 10.0
    const val MIN_PROGRESS_PER_SECOND = 0.5

    // Default VehicleType values
        // Car
    const val DEFAULT_CAR_LENGTH = 4.0
    const val DEFAULT_CAR_MAX_SPEED = 130.0
    const val DEFAULT_CAR_MAX_ACCELERATION = 15.0
    const val DEFAULT_CAR_STARTING_SPEED = 70.0
    const val DEFAULT_CAR_FREQUENCY = 1.0

        // Bike
    const val DEFAULT_BIKE_LENGTH = 2.0
    const val DEFAULT_BIKE_MAX_SPEED = 110.0
    const val DEFAULT_BIKE_MAX_ACCELERATION = 30.0
    const val DEFAULT_BIKE_STARTING_SPEED = 80.0
    const val DEFAULT_BIKE_FREQUENCY = 1.0

        // Truck
    const val DEFAULT_TRUCK_LENGTH = 8.0
    const val DEFAULT_TRUCK_MAX_SPEED = 80.0
    const val DEFAULT_TRUCK_MAX_ACCELERATION = 8.0
    const val DEFAULT_TRUCK_STARTING_SPEED = 50.0
    const val DEFAULT_TRUCK_FREQUENCY = 1.0


    // vehicle following distances and tolerances
    const val MIN_FOLLOWING_DISTANCE_IN_METERS = 5.0
    const val POSITION_TOLERANCE_IN_METERS = 0.01

    // intersection approach and queuing distances
    const val INTERSECTION_APPROACH_DISTANCE_IN_METERS = 8.0
    const val INTERSECTION_STOP_DISTANCE_IN_METERS = 7.5
    const val INTERSECTION_EXIT_DISTANCE_IN_METERS = 4.0
    const val INTERSECTION_BRAKING_BUFFER_IN_METERS = 20.0

    // debug option
    const val DEBUG_SIMULATION = false

    // Set to false on macOS if the custom undecorated fullscreen window blocks app startup.
    const val ENABLE_CUSTOM_FULLSCREEN_WINDOW = false

    // simulation timing
    const val MIN_SIMULATION_SPEED = 1
    const val MAX_SIMULATION_SPEED = 10
    var SIMULATION_SPEED = MIN_SIMULATION_SPEED
    const val SIMULATION_STEP_SECONDS = 1.0 / 60.0

    // braking deceleration and physics
    const val GRAVITY = 9.81
    const val CAR_BRAKING_DECELERATION = 9.0
    const val MOTORCYCLE_BRAKING_DECELERATION = 8.0
    const val TRUCK_BRAKING_DECELERATION = 6.5

    // Bundled playable levels are read from packaged resources; saved levels live in the user's home directory.
    val playableLevels: LevelJsonStore = LevelJsonStore.bundled("levels/playableLevels.json")
    var savedLevels: LevelJsonStore = LevelJsonStore.userDataStore()

    // default image used when no road-detection input is supplied
    const val ROAD_DETECTION_DEFAULT_IMAGE_PATH = "resources/roadExamples/road_with_curves.png"

    // Index of the camera OpenCV should open. 0 usually selects the default webcam;
    // with multiple connected cameras, 1, 2, ... can select another camera.
    const val ROAD_DETECTION_CAMERA_INDEX = 0

    // Number of initial camera frames to discard after opening the camera.
    // This stabilizes exposure, autofocus and white balance before detection.
    const val ROAD_DETECTION_CAMERA_WARMUP_FRAMES = 0

    const val ROAD_DETECTION_CAMERA_WIDTH = 640.0
    const val ROAD_DETECTION_CAMERA_HEIGHT = 480.0

    // Temporarily dims or hides projected roads while a camera snapshot is captured.
    // This prevents the projector feedback from confusing the next road-detection pass.
    const val ROAD_DETECTION_HIDE_PROJECTED_ROADS_DURING_CAPTURE = true
    const val ROAD_DETECTION_PROJECTED_ROAD_CAPTURE_ALPHA = 0.1
    const val ROAD_DETECTION_PROJECTED_ROAD_CAPTURE_DELAY_MS = 200L

    // real table size in centimeters; used to convert detected pixels into graph coordinates
    const val ROAD_DETECTION_TABLE_WIDTH_CM = 90.0
    const val ROAD_DETECTION_TABLE_HEIGHT_CM = 50.0
    const val ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM = 3.0
    const val ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES = 50.0

    // ChArUco table calibration. The square grid aspect ratio matches the physical table size.
    const val CHARUCO_SQUARES_X = 9
    const val CHARUCO_SQUARES_Y = 5
    const val CHARUCO_SQUARE_LENGTH_CM = 10.0
    const val CHARUCO_MARKER_LENGTH_CM = 7.0
    const val CHARUCO_RECTIFIED_WIDTH_PX = 900
    const val CHARUCO_RECTIFIED_HEIGHT_PX = 500
    const val CHARUCO_PROJECTION_WIDTH = UI.WINDOW_WIDTH
    const val CHARUCO_PROJECTION_HEIGHT = UI.WINDOW_HEIGHT
    const val CHARUCO_PROJECTION_MARGIN = 80
    const val CHARUCO_BOARD_IMAGE_WIDTH = 1800
    const val CHARUCO_BOARD_IMAGE_HEIGHT = 1000
    const val CHARUCO_BOARD_IMAGE_MARGIN = 80
    const val CHARUCO_BOARD_IMAGE_BORDER_BITS = 1
    const val CHARUCO_CALIBRATION_MIN_CORNERS = 8
    const val CHARUCO_CALIBRATION_MIN_INLIERS = 8
    const val CHARUCO_CALIBRATION_MIN_INLIER_RATIO = 0.70
    const val CHARUCO_CALIBRATION_MIN_COVERED_QUADRANTS = 3
    const val CHARUCO_CALIBRATION_RANSAC_REPROJECTION_THRESHOLD = 5.0

    // Projection control with a printed ArUco marker on the table.
    val PROJECTION_INPUT_MODE = ProjectionInputMode.FINGER_TOUCH

    // -1 accepts any marker from DICT_4X4_50; set a concrete id to restrict input to one marker.
    const val PROJECTION_CONTROL_MARKER_ID = -1
    const val PROJECTION_CONTROL_DETECTION_INTERVAL_SECONDS = 0.3
    const val PROJECTION_CONTROL_ROAD_BUILD_DETECTION_INTERVAL_SECONDS = 2.0
    const val PROJECTION_CONTROL_MARKER_STALE_SECONDS = 0.5
    const val PROJECTION_CONTROL_HOLD_SECONDS = 0.5
    const val PROJECTION_CONTROL_AFTER_PRESS_COOLDOWN_SECONDS = 2.0
    const val PROJECTION_BUTTON_HIT_BUFFER_PX = 24.0

    // Projection control with finger touch detection.
    const val PROJECTION_TOUCH_PALM_MODEL_PATH = "resources/models/hand/palm_detection_full_inf_post_192x192.onnx"
    const val PROJECTION_TOUCH_LANDMARK_MODEL_PATH = "resources/models/hand/hand_landmark_sparse_Nx3x224x224.onnx"
    const val PROJECTION_TOUCH_DEBUG_ENABLED = false
    const val PROJECTION_TOUCH_DEBUG_MAX_FRAMES = 100
    const val PROJECTION_TOUCH_PROTOTYPE_MAX_FRAMES = 100
    const val PROJECTION_TOUCH_MIN_CONFIDENCE = 0.5
    const val PROJECTION_TOUCH_MAX_PALM_CANDIDATES = 1
    const val PROJECTION_TOUCH_SMOOTHING_FRAMES = 2
    const val PROJECTION_TOUCH_MAX_FRAME_JUMP_PX = 80.0
    const val PROJECTION_TOUCH_BUTTON_HIT_BUFFER_PX = 48.0
    const val PROJECTION_TOUCH_SCREEN_MARGIN_PX = 80.0
    const val PROJECTION_TOUCH_SURFACE_WIDTH_CM = 90.0
    const val PROJECTION_TOUCH_SURFACE_HEIGHT_CM = 50.0

    // table extraction thresholds; ratios are relative to the source image size
    const val ROAD_DETECTION_TABLE_CLOSE_KERNEL_SIZE = 3

    // debug drawing sizes for OpenCV visualization images
    const val ROAD_DETECTION_DEBUG_LINE_THICKNESS = 3
    const val ROAD_DETECTION_DEBUG_LINE_TYPE = 8

    // HSV color ranges for extracting road masks by elevation level
    val ROAD_DETECTION_RED_HSV_LOW_RANGE = Scalar(0.0, 80.0, 80.0, 0.0)
    val ROAD_DETECTION_RED_HSV_LOW_RANGE_MAX = Scalar(10.0, 255.0, 255.0, 0.0)
    val ROAD_DETECTION_RED_HSV_HIGH_RANGE = Scalar(170.0, 80.0, 80.0, 0.0)
    val ROAD_DETECTION_RED_HSV_HIGH_RANGE_MAX = Scalar(180.0, 255.0, 255.0, 0.0)
    val ROAD_DETECTION_GREEN_HSV_RANGE = Scalar(35.0, 70.0, 70.0, 0.0)
    val ROAD_DETECTION_GREEN_HSV_RANGE_MAX = Scalar(85.0, 255.0, 255.0, 0.0)
    val ROAD_DETECTION_BLUE_HSV_RANGE = Scalar(95.0, 100.0, 80.0, 0.0)
    val ROAD_DETECTION_BLUE_HSV_RANGE_MAX = Scalar(125.0, 255.0, 255.0, 0.0)

    // mask cleanup settings; values scale with the selected resolution factor where needed
    const val ROAD_DETECTION_BLUE_ELEVATION = 2
    const val ROAD_DETECTION_BLUE_NOISE_KERNEL_SIZE = 3
    const val ROAD_DETECTION_MASK_CLOSE_BASE_KERNEL_SIZE = 11
    const val ROAD_DETECTION_MIN_COMPONENT_AREA_DEFAULT = 40.0
    const val ROAD_DETECTION_MIN_COMPONENT_AREA_BLUE = 80.0

    // contour and simplification thresholds in pixels/centimeters
    const val ROAD_DETECTION_MIN_CONTOUR_ROWS = 20
    const val ROAD_DETECTION_LOOP_APPROX_EPSILON = 5.0
    const val ROAD_DETECTION_SEGMENT_SIMPLIFICATION_EPSILON_CM = 0.05
    const val ROAD_DETECTION_GRAPH_POINT_MERGE_TOLERANCE_CM = 1.0

    // gap bridging between broken same-level road segments
    const val ROAD_DETECTION_MAX_GAP_DISTANCE_CM = 1.5
    const val ROAD_DETECTION_MAX_FORWARD_ANGLE_DEGREES = 60.0
    const val ROAD_DETECTION_MAX_DIRECTION_MISMATCH_DEGREES = 45.0
    const val ROAD_DETECTION_MAX_OCCLUDED_GAP_DISTANCE_CM = 24.0
    const val ROAD_DETECTION_MAX_OCCLUDED_GAP_FORWARD_ANGLE_DEGREES = 25.0
    const val ROAD_DETECTION_MAX_OCCLUDED_GAP_DIRECTION_MISMATCH_DEGREES = 30.0
    const val ROAD_DETECTION_MAX_OCCLUDED_GAP_LATERAL_OFFSET_CM = 2.0
    const val ROAD_DETECTION_SHORT_OCCLUDED_GAP_DISTANCE_CM = 4.5
    const val ROAD_DETECTION_SHORT_OCCLUDED_GAP_FORWARD_ANGLE_DEGREES = 35.0
    const val ROAD_DETECTION_SHORT_OCCLUDED_GAP_DIRECTION_MISMATCH_DEGREES = 60.0
    const val ROAD_DETECTION_SHORT_OCCLUDED_GAP_LATERAL_OFFSET_CM = 3.0
    const val ROAD_DETECTION_OCCLUDING_SEGMENT_DISTANCE_CM = 3.0
    const val ROAD_DETECTION_ENDPOINT_DIRECTION_SAMPLE_DISTANCE_CM = 4.0
    const val ROAD_DETECTION_DEBUG_OCCLUDED_BRIDGES = false

    // transition bridging between neighboring elevation levels
    const val ROAD_DETECTION_MAX_ELEVATION_TRANSITION_DISTANCE_CM = 3.0
    const val ROAD_DETECTION_MAX_ELEVATION_TRANSITION_FORWARD_ANGLE_DEGREES = 75.0
    const val ROAD_DETECTION_MAX_ELEVATION_TRANSITION_DIRECTION_MISMATCH_DEGREES = 90.0

    // detection of server transitions at the physical table boundary
    const val SERVER_TRANSITION_EDGE_TOLERANCE_CM = 2.0
    const val SERVER_TRANSITION_ENDPOINT_EXCLUSION_DISTANCE_CM = 3.0
    const val SERVER_TRANSITION_MATCH_DISTANCE_CM = 3.0
    const val SERVER_TRANSITION_STUB_LENGTH_CM = 4.0
    const val SERVER_TRANSITION_EDGE_CLEANUP_HALF_WIDTH_CM = 7.0
    const val SERVER_TRANSITION_INNER_CONNECT_MAX_DISTANCE_CM = 14.0

    // current road-detection resolution multiplier
    const val ROAD_DETECTION_RESOLUTION_FACTOR = 1.0

    // road rendering sizes in screen pixels
    const val ROAD_RENDERER_CENTER_STROKE_WIDTH = 18.0
    const val ROAD_RENDERER_SIDE_STRIP_WIDTH = 5.0
    const val ROAD_RENDERER_TOTAL_STROKE_WIDTH =
        ROAD_RENDERER_CENTER_STROKE_WIDTH + 2 * ROAD_RENDERER_SIDE_STRIP_WIDTH
    const val ROAD_RENDERER_ENDPOINT_LENGTH = 40.0
    const val ROAD_RENDERER_NEAREST_ROAD_SEARCH_RADIUS = 30.0
    const val ROAD_RENDERER_ENDPOINT_TRIM = 4.0
    const val ROAD_RENDERER_GRAPH_PADDING = 10.0
    const val ROAD_RENDERER_ENDPOINT_EXTENSION_MAX_DISTANCE_PX = 45.0

    // RoadView layout and simulation constants
    const val ROAD_VIEW_EDGE_DISTANCE = 30.0
    const val ROAD_VIEW_EXTENDER_WIDTH = 70.0
    const val ROAD_VIEW_BUTTON_DISTANCE = 80
    const val ROAD_VIEW_SETTINGS_ICON_INSET = 30
    const val ROAD_VIEW_ENDPOINT_ALIGNMENT_SCREEN_DISTANCE = 20.0
    const val ROAD_VIEW_ENDPOINT_ALIGNMENT_MAX_ANGLE_DEGREES = 45.0
    const val ROAD_VIEW_ENDPOINT_VALIDATION_DISTANCE_MULTIPLIER = 3.0
    const val ROAD_VIEW_SIMULATION_PIXELS_PER_METER = 6.79
    const val SIMULATION_GRAPH_UNITS_PER_METER = 0.4

    // SourceConfig layout constants
    const val SOURCE_UI_WINDOW_WIDTH = 700.0
    const val SOURCE_UI_WINDOW_HEIGHT = 180.0
    const val SOURCE_UI_WINDOW_MIN_DIST = 35.0
    const val SOURCE_UI_TEXT_SIZE = 25.0
    const val SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS = 15.0
    const val SOURCE_UI_COLOR_BUTTON_INNER_RADIUS = 13.0
    const val SOURCE_UI_COLOR_BUTTON_DISTANCE = SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS * 2 + 20
    const val SOURCE_UI_COLOR_BUTTON_PADDING = SOURCE_UI_COLOR_BUTTON_DISTANCE / 4
    const val SOURCE_UI_VERTICAL_BAR_X = 210.0
    const val SOURCE_UI_VERTICAL_BAR_PADDING = 10.0
    const val SOURCE_UI_VERTICAL_BAR_WIDTH = 3.0
    const val SOURCE_UI_COUNTER_X = 80.0
    const val SOURCE_UI_BUTTON_DIST_X = 50.0
    const val SOURCE_UI_VEHICLE_BUTTON_MINUS_X = 115.0
    const val SOURCE_UI_VEHICLE_BUTTON_PLUS_X = SOURCE_UI_VEHICLE_BUTTON_MINUS_X + SOURCE_UI_BUTTON_DIST_X
    const val SOURCE_UI_PARAMETER_START_X = SOURCE_UI_VERTICAL_BAR_X + 20.0
    const val SOURCE_UI_PARAMETER_Y_PADDING = 34.0
    const val SOURCE_UI_PARAMETER_BUTTON_Y_PADDING = 18.0
    const val SOURCE_UI_PARAMETER_Y_DIST = 40.0
    const val SOURCE_UI_PARAMETER_TEXT_LENGTH = 380.0

    // Settings layout constants
    const val SETTINGS_BOX_WIDTH = 700.0
    const val SETTINGS_BOX_HEIGHT = 400.0
    const val SETTINGS_PADDING_X = 50.0
    const val SETTINGS_PADDING_Y = 42.0
    const val SETTINGS_TEXT_SIZE = 26.0
    const val SETTINGS_LINE_HEIGHT = 4.0
    const val SETTINGS_BUTTON_WIDTH = UI.BUTTON_WIDTH / 2
    const val ADJUSTMENT_BUTTON_WIDTH = 35.0
    const val ADJUSTMENT_BUTTON_SPACING = 5.0
    const val SETTINGS_BUTTON_DIST_X = 15.0
    const val SETTINGS_BUTTON_DIST_Y = 2 * SETTINGS_PADDING_Y + UI.BUTTON_HEIGHT
    const val SETTINGS_MENU_BUTTON_WIDTH = 200.0

    // Friction coefficient named mu to stay consistent with mechanics
    const val WEATHER_SUN = 1.0
    const val WEATHER_RAIN = 0.5
    const val WEATHER_SNOW = 0.2
    var mu = WEATHER_SUN
    var detectionInterval = 5

    // Server constants
    const val BASE_URL = "https://traficsim.se.uni-kassel.de"
    var onlinePlay = true
}
