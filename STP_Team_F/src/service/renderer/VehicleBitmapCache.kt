package service.renderer

import korlibs.image.format.readBitmap
import korlibs.io.file.std.resourcesVfs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import service.VehicleBitmaps
import utils.PerformanceLog

/**
 * Caches vehicle bitmaps so scenes can reuse already loaded PNG assets.
 */
object VehicleBitmapCache {
    private var cachedBitmaps: VehicleBitmaps? = null
    private var loadingJob: Deferred<VehicleBitmaps>? = null

    /**
     * Starts loading vehicle bitmaps in the background if they are not cached yet.
     */
    @OptIn(DelicateCoroutinesApi::class)
    fun preload() {
        if (cachedBitmaps != null || loadingJob != null) return

        loadingJob = GlobalScope.async {
            loadBitmaps()
        }
    }

    /**
     * Returns the cached vehicle bitmaps or waits for the currently running loading job.
     *
     * If no preload has been started yet, this method loads the vehicle bitmaps itself
     * and stores them for later scene changes.
     */
    suspend fun load(): VehicleBitmaps {
        return PerformanceLog.measureSuspend("VehicleBitmapCache.load") {
        cachedBitmaps?.let { return@measureSuspend it }

        loadingJob?.let { job ->
            return@measureSuspend job.await().also { cachedBitmaps = it }
        }

        loadBitmaps().also { cachedBitmaps = it }
        }
    }

    /**
     * Reads all vehicle PNG resources and bundles them into a VehicleBitmaps instance.
     */
    private suspend fun loadBitmaps(): VehicleBitmaps {
        return PerformanceLog.measureSuspend("VehicleBitmapCache.loadBitmaps") {
        VehicleBitmaps(
            blueCarBitmap = resourcesVfs["vehicles/blue_car.png"].readBitmap(),
            redCarBitmap = resourcesVfs["vehicles/red_car.png"].readBitmap(),
            yellowCarBitmap = resourcesVfs["vehicles/yellow_car.png"].readBitmap(),
            greenCarBitmap = resourcesVfs["vehicles/green_car.png"].readBitmap(),
            whiteCarBitmap = resourcesVfs["vehicles/white_car.png"].readBitmap(),

            blueMotorcycleBitmap = resourcesVfs["vehicles/blue_motorcycle.png"].readBitmap(),
            redMotorcycleBitmap = resourcesVfs["vehicles/red_motorcycle.png"].readBitmap(),
            yellowMotorcycleBitmap = resourcesVfs["vehicles/yellow_motorcycle.png"].readBitmap(),
            greenMotorcycleBitmap = resourcesVfs["vehicles/green_motorcycle.png"].readBitmap(),
            whiteMotorcycleBitmap = resourcesVfs["vehicles/white_motorcycle.png"].readBitmap(),

            blueTruckBitmap = resourcesVfs["vehicles/blue_truck.png"].readBitmap(),
            redTruckBitmap = resourcesVfs["vehicles/red_truck.png"].readBitmap(),
            yellowTruckBitmap = resourcesVfs["vehicles/yellow_truck.png"].readBitmap(),
            greenTruckBitmap = resourcesVfs["vehicles/green_truck.png"].readBitmap(),
            whiteTruckBitmap = resourcesVfs["vehicles/white_truck.png"].readBitmap()
        )
        }
    }
}
