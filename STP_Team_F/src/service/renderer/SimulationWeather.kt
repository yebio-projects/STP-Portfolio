package service.renderer

import korlibs.image.color.Colors
import korlibs.io.lang.CloseableCancellable
import korlibs.io.lang.cancel
import korlibs.korge.view.Container
import korlibs.korge.view.Graphics
import korlibs.korge.view.GraphicsRenderer
import korlibs.korge.view.addUpdater
import korlibs.korge.view.graphics
import korlibs.math.geom.vector.StrokeInfo
import utils.ColorMode
import utils.Colorization
import utils.Constants
import utils.UI
import kotlin.random.Random
import kotlin.time.DurationUnit

private const val RAIN_DROP_COUNT = 40
private const val SNOW_FLAKE_COUNT = 35
private const val WEATHER_UPDATE_INTERVAL_SECONDS = 1.0 / 60.0
private const val MAX_WEATHER_STEP_SECONDS = 0.08

private val RAIN_COLOR = Colors["#5fa8ff"].withAd(0.82)
private val COLOR_BLIND_RAIN_LIGHT_COLOR = Colors["#4f4f4f"].withAd(0.88)
private val COLOR_BLIND_RAIN_DARK_COLOR = Colors["#d8d8d8"].withAd(0.9)
private val SNOW_COLOR = Colors.WHITE.withAd(0.95)
private val RAIN_STROKE = StrokeInfo(thickness = 10)
private val COLOR_BLIND_RAIN_STROKE = StrokeInfo(thickness = 10)
private val SNOW_STROKE = StrokeInfo(thickness = 5)

private data class WeatherParticle(
    var x: Double,
    var y: Double
)

class SimulationWeather(
    private val weatherLayer: Container
) {
    private var rainUpdater: CloseableCancellable? = null
    private var snowUpdater: CloseableCancellable? = null

    init {
        weatherLayer.mouseEnabled = false
    }

    fun applyCurrentWeather() {
        when (Constants.mu) {
            Constants.WEATHER_RAIN -> simulateRain()
            Constants.WEATHER_SNOW -> simulateSnow()
            else -> simulateSun()
        }
    }

    fun simulateSun() {
        clearWeather()
    }

    fun simulateRain() {
        clearWeather()

        val random = Random(17)
        val drops = List(RAIN_DROP_COUNT) {
            WeatherParticle(
                x = random.nextDouble(0.0, UI.WINDOW_WIDTH.toDouble()),
                y = random.nextDouble(-UI.WINDOW_HEIGHT.toDouble(), UI.WINDOW_HEIGHT.toDouble())
            )
        }

        val rainGraphics = weatherLayer.graphics(renderer = GraphicsRenderer.GPU) { _ -> }
        rainGraphics.mouseEnabled = false
        drawRain(rainGraphics, drops)

        var elapsedSeconds = 0.0
        rainUpdater = weatherLayer.addUpdater { dt ->
            elapsedSeconds += dt.toDouble(DurationUnit.SECONDS)
            if (elapsedSeconds < WEATHER_UPDATE_INTERVAL_SECONDS) return@addUpdater

            val stepSeconds = elapsedSeconds.coerceAtMost(MAX_WEATHER_STEP_SECONDS)
            elapsedSeconds = 0.0
            val fallDistance = stepSeconds * 420.0
            drops.forEachIndexed { index, drop ->
                drop.y += fallDistance
                drop.x -= fallDistance * 0.25

                if (drop.y > UI.WINDOW_HEIGHT + 30.0) {
                    drop.y = -30.0 - random.nextDouble(0.0, 120.0)
                    drop.x = (index * 37.0 + random.nextDouble(0.0, 80.0)) % UI.WINDOW_WIDTH
                }
                if (drop.x < -30.0) {
                    drop.x += UI.WINDOW_WIDTH + 60.0
                }
            }
            drawRain(rainGraphics, drops)
        }
    }

    fun simulateSnow() {
        clearWeather()

        val random = Random(29)
        val flakes = List(SNOW_FLAKE_COUNT) {
            WeatherParticle(
                x = random.nextDouble(0.0, UI.WINDOW_WIDTH.toDouble()),
                y = random.nextDouble(-UI.WINDOW_HEIGHT.toDouble(), UI.WINDOW_HEIGHT.toDouble())
            )
        }
        val snowGraphics = weatherLayer.graphics(renderer = GraphicsRenderer.GPU) { _ -> }
        snowGraphics.mouseEnabled = false
        drawSnow(snowGraphics, flakes)

        var elapsedSeconds = 0.0
        snowUpdater = weatherLayer.addUpdater { dt ->
            elapsedSeconds += dt.toDouble(DurationUnit.SECONDS)
            if (elapsedSeconds < WEATHER_UPDATE_INTERVAL_SECONDS) return@addUpdater

            val stepSeconds = elapsedSeconds.coerceAtMost(MAX_WEATHER_STEP_SECONDS)
            elapsedSeconds = 0.0
            val fallDistance = stepSeconds * 95.0
            flakes.forEachIndexed { index, flake ->
                flake.y += fallDistance
                flake.x += fallDistance * 0.12

                if (flake.y > UI.WINDOW_HEIGHT + 20.0) {
                    flake.y = -20.0 - random.nextDouble(0.0, 80.0)
                    flake.x = (index * 41.0 + random.nextDouble(0.0, 100.0)) % UI.WINDOW_WIDTH
                }
                if (flake.x > UI.WINDOW_WIDTH + 20.0) {
                    flake.x -= UI.WINDOW_WIDTH + 40.0
                }
            }
            drawSnow(snowGraphics, flakes)
        }
    }

    private fun drawRain(rainGraphics: Graphics, drops: List<WeatherParticle>) {
        if (Colorization.colorBlind) {
            drawColorBlindRain(rainGraphics, drops)
            return
        }

        rainGraphics.updateShape {
            stroke(RAIN_COLOR, RAIN_STROKE) {
                drops.forEach { drop ->
                    moveTo(drop.x, drop.y)
                    lineTo(drop.x - 10.0, drop.y + 30.0)
                }
            }
        }
    }

    private fun drawColorBlindRain(rainGraphics: Graphics, drops: List<WeatherParticle>) {
        val rainColor = when (Colorization.currentColorMode) {
            ColorMode.LIGHT -> COLOR_BLIND_RAIN_LIGHT_COLOR
            ColorMode.DARK -> COLOR_BLIND_RAIN_DARK_COLOR
        }

        rainGraphics.updateShape {
            stroke(rainColor, COLOR_BLIND_RAIN_STROKE) {
                drops.forEach { drop ->
                    moveTo(drop.x, drop.y)
                    lineTo(drop.x - 8.0, drop.y + 24.0)
                }
            }
        }
    }

    private fun drawSnow(snowGraphics: Graphics, flakes: List<WeatherParticle>) {
        snowGraphics.updateShape {
            stroke(SNOW_COLOR, SNOW_STROKE) {
                flakes.forEach { flake ->
                    moveTo(flake.x - 2.0, flake.y)
                    lineTo(flake.x + 2.0, flake.y)
                    moveTo(flake.x, flake.y - 2.0)
                    lineTo(flake.x, flake.y + 2.0)
                }
            }
        }
    }

    private fun clearWeather() {
        cancelWeatherUpdaters()
        weatherLayer.removeChildren()
    }

    private fun cancelWeatherUpdaters() {
        rainUpdater?.cancel()
        rainUpdater = null
        snowUpdater?.cancel()
        snowUpdater = null
    }
}
