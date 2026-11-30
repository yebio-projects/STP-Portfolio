package model

class Sink(
    x: Double,
    y: Double,
    elevation:Int,
    private val color: String,
    private var receivedCount: Int,
    graph: Graph,
    private var screenX: Double = -1.0,
    private var screenY: Double = -1.0,
) : Point(x, y, elevation,graph) {

    // Getter & Setter

    fun getColor(): String = color

    fun getScreenX(): Double = screenX
    fun getScreenY(): Double = screenY

    fun setScreenX(value: Double) { screenX = value }
    fun setScreenY(value: Double) { screenY = value }

    fun getReceivedCount(): Int = receivedCount
    fun setReceivedCount(value: Int) { receivedCount = value }


}
