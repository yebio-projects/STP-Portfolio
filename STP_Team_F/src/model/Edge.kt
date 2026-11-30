package model

class Edge(
    private var startPoint: Point,
    private var endPoint: Point,
    private var weight: Double,
    private var graph: Graph
) {

    init {
        startPoint.setEdge(this)
        endPoint.setEdge(this)
    }

    // Functions

    // Getter & Setter
    fun getWeight(): Double = weight

    fun getGraph(): Graph = graph
    fun setGraph(value: Graph) {
        if (graph === value) return
        val old = graph
        graph = value
        old.removeEdge(this)
        value.addEdge(this)
    }

    // Sync relation with Points
    fun getStartPoint(): Point = startPoint
    fun setStartPoint(value: Point) {
        if (startPoint === value) return
        startPoint.setEdge(null)
        startPoint = value
        startPoint.setEdge(this)
    }

    fun getEndPoint(): Point = endPoint
    fun setEndPoint(value: Point) {
        if (endPoint === value) return
        endPoint.setEdge(null)
        endPoint = value
        endPoint.setEdge(this)
    }

    fun setWeight(value: Double) {
        weight = value
    }
}
