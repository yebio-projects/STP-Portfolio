package model

class Level(
    private val id: Int,
    private val description: String,
    private val sinks: List<Sink>,
    private val sources: List<Source>,
    private val transitions: MutableList<Transition> = mutableListOf()
) {
    constructor(
        id: Int,
        description: String,
        sinks: List<Sink>,
        source: Source
    ) : this(
        id,
        description,
        sinks,
        listOf(source))

    // Attributes

    // Sync relation with Roadwork
    private val roadNetwork: RoadNetwork = RoadNetwork()
    // Will be extended when Saving is implemented

    private var savedAt: String? = null
    private var saveStateId: String? = null
    private val simulationResults: MutableList<SimpleSimulationResult> = mutableListOf()

    init {
        if (sources.isEmpty()) {
            throw IllegalArgumentException("Level needs at least one source")
        }
        roadNetwork.setGraph(sources.first().getGraph())
    }

    // Getter & Setter

    fun getId(): Int = id

    fun getDescription(): String = description

    fun getSinks(): List<Sink> = sinks

    fun getSources(): List<Source> = sources

    fun getTransitions(): List<Transition> = transitions

    fun addTransition(transition: Transition) {
        if (transitions.any { it.nodeId == transition.nodeId }) return
        transitions.add(transition)
    }

    /** Rebinds a server transition to a newly detected graph while preserving its node ID. */
    fun replaceTransition(transition: Transition) {
        transitions.removeAll { it.nodeId == transition.nodeId }
        transitions.add(transition)
    }

    fun removeTransition(transition: Transition) {
        transitions.remove(transition)
    }

    fun removeTransitionByNodeId(nodeId: String) {
        transitions.filter { it.nodeId == nodeId }.forEach { transition ->
            val graph = transition.getGraph()
            graph.getEdges()
                .filter { edge ->
                    edge.getStartPoint() === transition || edge.getEndPoint() === transition
                }
                .toList()
                .forEach(graph::removeEdge)
            graph.removePoint(transition)
        }
        transitions.removeAll { it.nodeId == nodeId }
    }

    fun retainTransitionsByNodeIds(nodeIds: Set<String>) {
        transitions
            .filterNot { it.nodeId in nodeIds }
            .map { it.nodeId }
            .distinct()
            .forEach(::removeTransitionByNodeId)
    }

    fun removeTransitionsNotBelongingToField(fieldId: String) {
        transitions
            .filterNot { it.fromField == fieldId || it.toField == fieldId }
            .map { it.nodeId }
            .distinct()
            .forEach(::removeTransitionByNodeId)
    }

    fun getSource(): Source = sources.first()

    fun getRoadNetwork(): RoadNetwork = roadNetwork

    fun getSavedAt(): String? = savedAt

    fun setSavedAt(value: String?) {
        savedAt = value
    }

    fun getSaveStateId(): String? = saveStateId

    fun setSaveStateId(value: String?) {
        saveStateId = value
    }

    fun getSimulationResults(): List<SimpleSimulationResult> = simulationResults.toList()

    fun addSimulationResult(result: SimpleSimulationResult) {
        simulationResults.add(result)
    }

    fun setSimulationResults(results: List<SimpleSimulationResult>) {
        simulationResults.clear()
        simulationResults.addAll(results)
    }

    fun attachGraph(graph: Graph) {
        roadNetwork.setGraph(graph)
    }
}
