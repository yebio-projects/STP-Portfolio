package model

open class Point(
    private val x: Double,
    private val y: Double,
    private val elevation: Int,
    private var graph: Graph
) {
    // Attributes

    init {
        graph.addPoint(this)
    }

    private var vehicle: Vehicle? = null

    private var edge: Edge? = null



    // calculates distance (euklid) between two points
    fun distanceTo(other: Point): Double {
        val dx = other.getX() - this.getX()
        val dy = other.getY() - this.getY()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    // generates new point on road between this and target, and t is current position of vehicle between both points
    fun interpolateTo(target: Point, t: Double): Point {
        val newX = this.getX() + (target.getX() - this.getX()) * t
        val newY = this.getY() + (target.getY() - this.getY()) * t
        val newElevation = if (t < 0.5) this.getElevation() else target.getElevation()
        val graphTemp = Graph()
        return Point(newX, newY, newElevation,graphTemp)
    }

    // Getter & Setter

    fun getX(): Double = x

    fun getY(): Double = y

    fun getElevation(): Int = elevation

    // Sync relation with Graph
    fun getGraph(): Graph = graph
    fun setGraph(value: Graph) {
        if (graph === value) return
        val old = graph
        graph = value
        old.removePoint(this)
        value.addPoint(this)
    }

    // Sync relation with Vehicle
    fun getVehicle(): Vehicle? = vehicle
    fun setVehicle(value: Vehicle?) {
        if (vehicle === value) return
        val old = vehicle
        vehicle = value
        old?.setPoint(null)
        value?.setPoint(this)
    }

    fun getEdge(): Edge? = edge
    fun setEdge(value: Edge?) { edge = value }
}
