package model

class Transition(
    x: Double,
    y: Double,
    graph: Graph,
    isSending: Boolean,
    val fromField: String,
    val toField: String,
    val nodeId: String,
    val biDirectionalWay: Boolean = false,
    elevation: Int = 0
) : Point(x, y, elevation, graph) {

    /** Whether vehicles may leave this field through the transition. */
    val isSending: Boolean = biDirectionalWay || isSending

    /** Whether vehicles may enter this field through the transition. */
    val isReceiving: Boolean
        get() = biDirectionalWay || !isSending

}
