# Touch Detection Memory Follow-Up

## Problem

The current finger touch detection path still accumulates memory over time, even after fixing the largest OpenCV `Mat` leaks and reducing ONNX Runtime memory growth.

The remaining growth is likely caused by repeated native allocations in the live detection loop. The most suspicious part is `ProjectionTouchDetectionService.createRotatedHandCrop`.

## Current Expensive Approach

The current implementation creates a large padded image for every detected hand candidate:

1. Calculate the diagonal size of the full camera frame.
2. Allocate a large square `Mat`.
3. Copy the full camera image into the padded image.
4. Rotate the entire padded image with `warpAffine`.
5. Extract a smaller hand crop from the rotated image.
6. Resize/preprocess the crop for the landmark ONNX model.

For a `640x480` camera frame this can create an intermediate image of roughly `1600x1600` pixels per detection. Even if `release()` is called correctly, this creates heavy native allocation pressure every detection tick.

## Proposed Fix

Replace the current full-frame padded rotation with a direct affine transform into the landmark input size.

Instead of:

- allocate large padded frame
- rotate whole padded frame
- crop hand region
- resize to `224x224`

do:

- build one affine transform from camera coordinates directly into a `224x224` destination crop
- call `warpAffine(image, crop, transform, Size(224, 224))`
- run landmark detection on that crop

This avoids the large temporary padded and rotated Mats completely.

## Expected Benefit

This should greatly reduce:

- native OpenCV allocations per frame
- memory churn in the detection loop
- pressure on JavaCPP/OpenCV native cleanup
- long-running RSS growth

It may also improve runtime performance because OpenCV only warps the final `224x224` output instead of a much larger intermediate image.

## Implementation Notes

The `HandCrop` metadata needs to change. Instead of storing padded image coordinates, it should store enough information to map landmark coordinates back to the original camera image:

- `sourceCenterX`
- `sourceCenterY`
- `sourcePixelsPerCropPixel`
- `angleDegrees`
- `palmScore`

The affine transform should map source camera coordinates into crop coordinates:

```kotlin
val cropSize = max(rect.width, rect.height)
val sourcePixelsPerCropPixel = cropSize / LANDMARK_INPUT_SIZE
val cropCenter = LANDMARK_INPUT_SIZE / 2.0
val angle = Math.toRadians(rect.angleDegrees)
val cosA = cos(angle)
val sinA = sin(angle)
val destinationPixelsPerSourcePixel = LANDMARK_INPUT_SIZE / cropSize
```

Then create a `2x3` transform matrix and call:

```kotlin
warpAffine(
    image,
    crop,
    transform,
    Size(LANDMARK_INPUT_SIZE, LANDMARK_INPUT_SIZE)
)
```

After landmark detection, map crop coordinates back into camera coordinates with the inverse transform:

```kotlin
val dx = cropX - LANDMARK_INPUT_SIZE / 2.0
val dy = cropY - LANDMARK_INPUT_SIZE / 2.0

val sourceX = crop.sourceCenterX +
    crop.sourcePixelsPerCropPixel * (cosA * dx + sinA * dy)

val sourceY = crop.sourceCenterY +
    crop.sourcePixelsPerCropPixel * (-sinA * dx + cosA * dy)
```

## Files To Change

- `src/service/ProjectionTouchDetectionService.kt`

Relevant methods:

- `createRotatedHandCrop`
- `mapLandmarksToCameraImage`
- `HandCrop` data class

## Validation

After implementing:

1. Run `./gradlew compileKotlinJvm`.
2. Start the app and test touch detection.
3. Watch memory for at least several minutes.
4. Compare landmark positions before and after the change using diagnostics if needed.
5. Verify that finger-to-screen calibration still maps touches correctly.

## If Memory Still Grows

If memory still grows after this change, next checks should be:

- whether JVM heap or native RSS is growing
- whether ONNX Runtime output extraction via `flattenFloats(output[x].value)` creates retained objects
- whether JavaCPP native pointer deallocation needs explicit GC pressure or object reuse
- whether lowering `PROJECTION_CONTROL_DETECTION_INTERVAL_SECONDS` frequency further stabilizes memory
