# Phase 4 — Pseudocode: ViewModel, CompassView & MainActivity

> **Modules:** QiblaViewModel, CompassView, MainActivity
> **Convention:** `// TEST:` marks TDD anchors

---

## 1. QiblaViewModel

**File:** `app/src/main/java/com/dursunkatar/kibleyon/QiblaViewModel.kt`
**Responsibility:** MVVM ViewModel — combine sensor azimuth + location to produce UI state.
**Dependencies:** QiblaCalculator, CompassSensorManager, LocationProvider.

```pseudo
// UI State data class — immutable snapshot for the view layer
data class QiblaUiState(
    needleRotation: Float = 0f,         // [0, 360) — rotation angle for compass needle
    qiblaBearing: Float = 0f,           // [0, 360) — absolute bearing to Kaaba
    deviceAzimuth: Float = 0f,          // [0, 360) — current filtered azimuth
    isLocationAvailable: Boolean = false,
    isSensorAvailable: Boolean = false,
    needsCalibration: Boolean = false,
    isAtKaaba: Boolean = false,
    errorMessage: String? = null
)

class QiblaViewModel(
    private compassSensor: CompassSensorManager,
    private locationProvider: LocationProvider,
    private calculator: QiblaCalculator = QiblaCalculator
) extends ViewModel,
  implements CompassSensorManager.Listener,
             LocationProvider.Listener:

    // State holders
    private _uiState = MutableStateFlow(QiblaUiState())
    public uiState: StateFlow<QiblaUiState> = _uiState.asStateFlow()

    private currentLatitude: Double? = null
    private currentLongitude: Double? = null
    private currentAzimuth: Float = 0f

    // --- Initialization ---

    function init():
        compassSensor.setListener(this)
        locationProvider.setListener(this)
    end function

    // --- Sensor Callbacks ---

    // TEST: onAzimuthChanged updates deviceAzimuth in state
    // TEST: onAzimuthChanged computes needleRotation when location is available
    // TEST: onAzimuthChanged does NOT compute needleRotation when location is unavailable
    // TEST: onAzimuthChanged keeps needleRotation in [0, 360)
    override function onAzimuthChanged(azimuth: Float):
        currentAzimuth = azimuth

        lat = currentLatitude
        lon = currentLongitude

        if lat != null && lon != null:
            qiblaBearing = calculator.calculateBearing(lat, lon).toFloat()
            needleRotation = computeNeedleRotation(qiblaBearing, azimuth)

            _uiState.update { state ->
                state.copy(
                    deviceAzimuth = azimuth,
                    qiblaBearing = qiblaBearing,
                    needleRotation = needleRotation
                )
            }
        else:
            _uiState.update { state ->
                state.copy(deviceAzimuth = azimuth)
            }
        end if
    end function

    // TEST: onAccuracyChanged sets needsCalibration=true for UNRELIABLE
    // TEST: onAccuracyChanged sets needsCalibration=true for ACCURACY_LOW
    // TEST: onAccuracyChanged sets needsCalibration=false for ACCURACY_MEDIUM
    // TEST: onAccuracyChanged sets needsCalibration=false for ACCURACY_HIGH
    override function onAccuracyChanged(accuracy: Int):
        needsCal = accuracy == SENSOR_STATUS_UNRELIABLE
                || accuracy == SENSOR_STATUS_ACCURACY_LOW

        _uiState.update { state ->
            state.copy(needsCalibration = needsCal)
        }
    end function

    // --- Location Callbacks ---

    // TEST: onLocationReceived updates isLocationAvailable to true
    // TEST: onLocationReceived clears errorMessage
    // TEST: onLocationReceived detects isAtKaaba when within 50m
    // TEST: onLocationReceived recalculates bearing with new location
    // TEST: onLocationReceived stores latitude and longitude
    override function onLocationReceived(latitude: Double, longitude: Double):
        currentLatitude = latitude
        currentLongitude = longitude

        atKaaba = calculator.isAtKaaba(latitude, longitude)
        qiblaBearing = calculator.calculateBearing(latitude, longitude).toFloat()
        needleRotation = computeNeedleRotation(qiblaBearing, currentAzimuth)

        _uiState.update { state ->
            state.copy(
                isLocationAvailable = true,
                isAtKaaba = atKaaba,
                qiblaBearing = qiblaBearing,
                needleRotation = needleRotation,
                errorMessage = null
            )
        }
    end function

    // TEST: onLocationError sets errorMessage in state
    // TEST: onLocationError sets isLocationAvailable to false
    override function onLocationError(message: String):
        _uiState.update { state ->
            state.copy(
                errorMessage = message,
                isLocationAvailable = false
            )
        }
    end function

    // --- Lifecycle ---

    // TEST: startSensors returns true when sensor is available
    // TEST: startSensors returns false and sets isSensorAvailable=false when no sensor
    // TEST: startSensors sets isSensorAvailable in state
    function startSensors() -> Boolean:
        available = compassSensor.start()
        _uiState.update { state ->
            state.copy(isSensorAvailable = available)
        }
        return available
    end function

    // TEST: stopSensors calls compassSensor.stop()
    function stopSensors():
        compassSensor.stop()
    end function

    // TEST: requestLocation delegates to locationProvider
    function requestLocation():
        locationProvider.requestSingleLocation()
    end function

    // TEST: stopLocation delegates to locationProvider
    function stopLocation():
        locationProvider.stopUpdates()
    end function

    override function onCleared():
        stopSensors()
        stopLocation()
    end function

    // --- Helper ---

    // TEST: computeNeedleRotation(152.5, 0) → 152.5
    // TEST: computeNeedleRotation(152.5, 152.5) → 0.0
    // TEST: computeNeedleRotation(10, 350) → 20.0
    // TEST: computeNeedleRotation(350, 10) → 340.0
    // TEST: computeNeedleRotation result is always in [0, 360)
    private function computeNeedleRotation(
        qiblaBearing: Float,
        deviceAzimuth: Float
    ) -> Float:
        rotation = qiblaBearing - deviceAzimuth
        return (rotation + 360) mod 360
    end function

end class
```

### Test Strategy for QiblaViewModel

- **Mock** CompassSensorManager, LocationProvider, QiblaCalculator.
- Capture listener callbacks to simulate sensor/location events.
- Verify StateFlow emissions match expected QiblaUiState.
- Use `Turbine` library for StateFlow testing.

---

## 2. CompassView

**File:** `app/src/main/java/com/dursunkatar/kibleyon/CompassView.kt`
**Responsibility:** Custom View — draw compass rose, cardinal directions, and animated Qibla needle.
**Dependencies:** Android Canvas API.

```pseudo
class CompassView(context: Context, attrs: AttributeSet?) extends View:

    // Paint objects (initialized once, reused)
    private compassPaint   = Paint(ANTI_ALIAS_FLAG)  // outer circle
    private tickPaint      = Paint(ANTI_ALIAS_FLAG)  // degree ticks
    private cardinalPaint  = Paint(ANTI_ALIAS_FLAG)  // N, E, S, W text
    private needlePaint    = Paint(ANTI_ALIAS_FLAG)  // qibla needle
    private kaabaPaint     = Paint(ANTI_ALIAS_FLAG)  // kaaba icon/indicator
    private centerDotPaint = Paint(ANTI_ALIAS_FLAG)  // center dot

    // State
    private targetRotation: Float = 0f       // target needle angle
    private currentDrawRotation: Float = 0f  // animated current angle
    private showNeedle: Boolean = true

    // Animation
    private constant ANIMATION_SPEED = 0.1f  // interpolation factor per frame

    // --- Public API ---

    // TEST: setQiblaRotation stores rotation and triggers invalidate
    // TEST: setQiblaRotation normalizes input to [0, 360)
    function setQiblaRotation(rotation: Float):
        targetRotation = (rotation + 360) mod 360
        invalidate()
    end function

    // TEST: setNeedleVisible(false) hides needle (for at-Kaaba state)
    // TEST: setNeedleVisible(true) shows needle
    function setNeedleVisible(visible: Boolean):
        showNeedle = visible
        invalidate()
    end function

    // --- Drawing ---

    // TEST: onDraw draws compass circle within view bounds
    // TEST: onDraw draws 360 tick marks (major every 30°, minor every 10°)
    // TEST: onDraw draws cardinal labels N, E, S, W
    // TEST: onDraw rotates canvas by -currentDrawRotation for compass rose
    // TEST: onDraw draws Qibla needle when showNeedle is true
    // TEST: onDraw does NOT draw needle when showNeedle is false
    override function onDraw(canvas: Canvas):
        centerX = width / 2f
        centerY = height / 2f
        radius  = min(centerX, centerY) * 0.85f

        // Animate toward target using shortest-path interpolation
        currentDrawRotation = animateToTarget(currentDrawRotation, targetRotation)

        // --- Layer 1: Compass Rose (rotates with device) ---
        // The rose stays fixed relative to north; device rotation
        // is already factored into needleRotation by ViewModel.
        // We do NOT rotate the background — the needle rotates instead.

        drawCompassCircle(canvas, centerX, centerY, radius)
        drawTickMarks(canvas, centerX, centerY, radius)
        drawCardinalLabels(canvas, centerX, centerY, radius)

        // --- Layer 2: Qibla Needle (rotated) ---
        if showNeedle:
            canvas.save()
            canvas.rotate(currentDrawRotation, centerX, centerY)
            drawQiblaNeedle(canvas, centerX, centerY, radius)
            canvas.restore()
        end if

        // --- Layer 3: Center Dot ---
        drawCenterDot(canvas, centerX, centerY)

        // Request next frame if still animating
        if abs(currentDrawRotation - targetRotation) > 0.5:
            invalidate()
        end if
    end function

    // --- Private Drawing Helpers ---

    private function drawCompassCircle(canvas, cx, cy, radius):
        compassPaint.style = STROKE
        compassPaint.strokeWidth = 3f
        compassPaint.color = COLOR_COMPASS_RING  // from theme/resource
        canvas.drawCircle(cx, cy, radius, compassPaint)
    end function

    private function drawTickMarks(canvas, cx, cy, radius):
        for angle in 0 until 360:
            canvas.save()
            canvas.rotate(angle.toFloat(), cx, cy)

            if angle mod 30 == 0:
                // Major tick
                tickPaint.strokeWidth = 3f
                tickLength = radius * 0.1f
            else if angle mod 10 == 0:
                // Minor tick
                tickPaint.strokeWidth = 1.5f
                tickLength = radius * 0.05f
            else:
                canvas.restore()
                continue
            end if

            tickPaint.color = COLOR_TICK
            startY = cy - radius
            endY = startY + tickLength
            canvas.drawLine(cx, startY, cx, endY, tickPaint)

            canvas.restore()
        end for
    end function

    private function drawCardinalLabels(canvas, cx, cy, radius):
        labels = mapOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
        cardinalPaint.textSize = radius * 0.12f
        cardinalPaint.textAlign = CENTER

        for (angle, label) in labels:
            canvas.save()
            canvas.rotate(angle.toFloat(), cx, cy)

            cardinalPaint.color = if angle == 0 then COLOR_NORTH else COLOR_CARDINAL
            yPos = cy - radius + radius * 0.18f
            canvas.drawText(label, cx, yPos, cardinalPaint)

            canvas.restore()
        end for
    end function

    private function drawQiblaNeedle(canvas, cx, cy, radius):
        needlePaint.color = COLOR_QIBLA_NEEDLE
        needlePaint.style = FILL

        // Triangle needle pointing up (toward rotation direction)
        needleWidth = radius * 0.06f
        needleLength = radius * 0.75f

        path = Path()
        path.moveTo(cx, cy - needleLength)           // tip
        path.lineTo(cx - needleWidth, cy)             // base left
        path.lineTo(cx + needleWidth, cy)             // base right
        path.close()

        canvas.drawPath(path, needlePaint)

        // Kaaba icon at tip
        kaabaPaint.color = COLOR_KAABA_ICON
        kaabaSize = radius * 0.08f
        canvas.drawRect(
            cx - kaabaSize, cy - needleLength - kaabaSize * 2,
            cx + kaabaSize, cy - needleLength,
            kaabaPaint
        )
    end function

    private function drawCenterDot(canvas, cx, cy):
        centerDotPaint.color = COLOR_CENTER
        centerDotPaint.style = FILL
        canvas.drawCircle(cx, cy, 8f, centerDotPaint)
    end function

    // --- Animation Helper ---

    // TEST: animateToTarget(10, 15, 0.1) → 10.5
    // TEST: animateToTarget(350, 5, 0.1) → 351.5 (shortest path across 0°)
    // TEST: animateToTarget(5, 350, 0.1) → 3.5 (shortest path reverse)
    // TEST: animateToTarget(180, 180, 0.1) → 180 (no change)
    private function animateToTarget(current: Float, target: Float) -> Float:
        delta = target - current

        // Shortest path around circle
        if delta > 180:
            delta = delta - 360
        end if
        if delta < -180:
            delta = delta + 360
        end if

        result = current + ANIMATION_SPEED * delta
        return (result + 360) mod 360
    end function

    // --- Accessibility ---

    // TEST: getContentDescription returns formatted angle string
    function updateAccessibility(qiblaBearing: Float):
        contentDescription = "Kıble yönü ${qiblaBearing.roundToInt()} derece"
    end function

end class
```

### Test Strategy for CompassView

- **`animateToTarget`**: Extract as companion/static for pure unit testing.
- **Drawing**: Verify via screenshot tests (Paparazzi) or manual QA.
- **Accessibility**: Verify `contentDescription` is set correctly.

---

## 3. MainActivity

**File:** `app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt`
**Responsibility:** Lifecycle, permission handling, UI binding, error display.
**Dependencies:** QiblaViewModel, CompassView, AndroidX Activity APIs.

```pseudo
class MainActivity extends AppCompatActivity:

    private viewModel: QiblaViewModel   // by viewModels() with factory
    private compassView: CompassView    // from layout
    private calibrationBanner: View     // calibration warning UI
    private errorContainer: View        // error display UI
    private errorText: TextView
    private qiblaDegreeText: TextView   // numeric bearing display
    private atKaabaMessage: View        // "Kabe'desiniz!" display

    // Permission launcher
    private permissionLauncher = registerForActivityResult(
        RequestPermission()
    ) { isGranted ->
        handlePermissionResult(isGranted)
    }

    // --- Lifecycle ---

    // TEST: onCreate initializes views and checks permission
    override function onCreate(savedInstanceState: Bundle?):
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Lock to portrait (EC-007)
        requestedOrientation = SCREEN_ORIENTATION_PORTRAIT

        // Bind views
        compassView = findViewById(R.id.compassView)
        calibrationBanner = findViewById(R.id.calibrationBanner)
        errorContainer = findViewById(R.id.errorContainer)
        errorText = findViewById(R.id.errorText)
        qiblaDegreeText = findViewById(R.id.qiblaDegreeText)
        atKaabaMessage = findViewById(R.id.atKaabaMessage)

        // Initialize ViewModel with dependencies
        viewModel = createViewModel()

        // Observe UI state
        observeState()

        // Check permissions
        checkLocationPermission()
    end function

    // TEST: onResume starts sensors and location when permission granted
    override function onResume():
        super.onResume()
        if hasLocationPermission():
            sensorAvailable = viewModel.startSensors()
            if not sensorAvailable:
                showNoSensorError()
            end if
            viewModel.requestLocation()
        end if
    end function

    // TEST: onPause stops sensors and location
    override function onPause():
        super.onPause()
        viewModel.stopSensors()
        viewModel.stopLocation()
    end function

    // --- Permission Handling ---

    // TEST: checkLocationPermission launches request when not granted
    // TEST: checkLocationPermission proceeds directly when already granted
    private function checkLocationPermission():
        if hasLocationPermission():
            onPermissionGranted()
        else if shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION):
            showPermissionRationale()
        else:
            permissionLauncher.launch(ACCESS_FINE_LOCATION)
        end if
    end function

    // TEST: handlePermissionResult starts sensors on grant
    // TEST: handlePermissionResult shows rationale on denial
    private function handlePermissionResult(isGranted: Boolean):
        if isGranted:
            onPermissionGranted()
        else:
            if shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION):
                showPermissionRationale()
            else:
                // Permanently denied
                showSettingsDialog()
            end if
        end if
    end function

    private function onPermissionGranted():
        sensorAvailable = viewModel.startSensors()
        if not sensorAvailable:
            showNoSensorError()
            return
        end if
        viewModel.requestLocation()
    end function

    private function showPermissionRationale():
        AlertDialog.Builder(this)
            .setTitle("Konum İzni Gerekli")
            .setMessage("Kıble yönünü hesaplamak için konumunuza ihtiyacımız var.")
            .setPositiveButton("İzin Ver") { ->
                permissionLauncher.launch(ACCESS_FINE_LOCATION)
            }
            .setNegativeButton("İptal", null)
            .show()
    end function

    private function showSettingsDialog():
        AlertDialog.Builder(this)
            .setTitle("Konum İzni Gerekli")
            .setMessage("Lütfen uygulama ayarlarından konum iznini açın.")
            .setPositiveButton("Ayarlar") { ->
                // Open app settings intent
                intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.fromParts("package", packageName, null)
                startActivity(intent)
            }
            .setNegativeButton("İptal", null)
            .show()
    end function

    private function hasLocationPermission() -> Boolean:
        return checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED
    end function

    // --- State Observation ---

    private function observeState():
        // Collect StateFlow in lifecycle-aware scope
        lifecycleScope.launch:
            repeatOnLifecycle(Lifecycle.State.STARTED):
                viewModel.uiState.collect { state ->
                    updateUI(state)
                }
            end repeatOnLifecycle
        end launch
    end function

    // TEST: updateUI shows compass when sensor and location available
    // TEST: updateUI hides needle and shows message when isAtKaaba
    // TEST: updateUI shows calibration banner when needsCalibration
    // TEST: updateUI shows error when errorMessage is not null
    // TEST: updateUI shows no-sensor error when isSensorAvailable is false
    private function updateUI(state: QiblaUiState):
        // Error state
        if state.errorMessage != null:
            errorContainer.visibility = VISIBLE
            errorText.text = state.errorMessage
        else:
            errorContainer.visibility = GONE
        end if

        // Calibration banner
        calibrationBanner.visibility =
            if state.needsCalibration then VISIBLE else GONE

        // At-Kaaba state
        if state.isAtKaaba:
            atKaabaMessage.visibility = VISIBLE
            compassView.setNeedleVisible(false)
        else:
            atKaabaMessage.visibility = GONE
            compassView.setNeedleVisible(true)
        end if

        // Update compass
        compassView.setQiblaRotation(state.needleRotation)

        // Update numeric display
        qiblaDegreeText.text = "${state.qiblaBearing.roundToInt()}°"

        // Accessibility
        compassView.updateAccessibility(state.qiblaBearing)
    end function

    // --- Error Display ---

    private function showNoSensorError():
        errorContainer.visibility = VISIBLE
        errorText.text = "Bu cihazda pusula sensörü bulunamadı."
        compassView.visibility = GONE
    end function

    // --- ViewModel Factory ---

    private function createViewModel() -> QiblaViewModel:
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        fusedClient = LocationServices.getFusedLocationProviderClient(this)

        compassSensor = CompassSensorManager(sensorManager)
        locationProv  = LocationProvider(fusedClient)

        return ViewModelProvider(this, QiblaViewModelFactory(
            compassSensor, locationProv
        ))[QiblaViewModel::class]
    end function

end class

// --- ViewModel Factory ---

class QiblaViewModelFactory(
    private compassSensor: CompassSensorManager,
    private locationProvider: LocationProvider
) extends ViewModelProvider.Factory:

    override function <T : ViewModel> create(modelClass: Class<T>) -> T:
        return QiblaViewModel(compassSensor, locationProvider) as T
    end function

end class
```

### Test Strategy for MainActivity

- **Permission flow**: Instrumented tests with `GrantPermissionRule` or Espresso.
- **UI state binding**: Verify view visibility changes via Espresso.
- **Lifecycle**: Verify sensor start/stop with mock ViewModel.
- **Error states**: Snapshot tests for each error configuration.
