package service.server

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import model.Graph
import model.Sink
import model.Source
import service.camera.RequiredTransition
import service.camera.TransitionDetector

/** Reconciles the transitions required by a detected graph with the server state. */
class ServerTransitionDetectionCoordinator(
    private val client: ServerConnectionClient,
    private val detector: TransitionDetector = TransitionDetector()
) {
    private val synchronizationMutex = Mutex()

    suspend fun synchronizeNewTransitions(
        graph: Graph,
        sources: List<Source>,
        sinks: List<Sink>
    ): List<ServerTransition> = synchronizationMutex.withLock {
        val currentFieldId = client.getConnectedFieldId() ?: return@withLock emptyList()
        val fields = client.refreshWorldFields()
        val existingTransitions = fields
            .flatMap { it.fieldTransitions }
            .distinctBy { it.nodeId }
            .filter { it.fromFieldId == currentFieldId || it.toFieldId == currentFieldId }
        val currentField = fields.firstOrNull { it.fieldId == currentFieldId }
            ?: return@withLock emptyList()
        val required = detector.detectRequiredTransitions(
            graph = graph,
            sources = sources,
            sinks = sinks,
            currentField = currentField,
            worldFields = fields
        )

        val matches = matchOneToOne(required, existingTransitions)
        val reusedNodeIds = matches.values.mapTo(mutableSetOf()) { it.nodeId }
        val removedTransitions = existingTransitions
            .filterNot { it.nodeId in reusedNodeIds }
            .filter { transition ->
                client.isLocallyCreatedTransition(
                    nodeId = transition.nodeId,
                    fieldId = currentFieldId
                )
            }
        removedTransitions.forEach { transition ->
            runCatching {
                client.deleteTransition(transition.nodeId, fieldId = currentFieldId)
            }.onFailure { cause ->
                client.logDebug {
                    "[ServerTransitionDetection] Could not delete transition ${transition.nodeId}: ${cause.message}"
                }
            }
        }

        val addedTransitions = mutableListOf<ServerTransition>()
        required.forEach { candidate ->
            val existingMatch = matches[candidate]
            if (existingMatch != null) {
                client.connectTransitionToGraph(existingMatch, graph, candidate.roadEnd)
            } else {
                val refreshedMatch = refreshActiveTransitions(currentFieldId)
                    .let { transitions -> candidate.closestMatch(transitions) }
                if (refreshedMatch != null) {
                    client.connectTransitionToGraph(refreshedMatch, graph, candidate.roadEnd)
                    return@forEach
                }

                runCatching {
                    client.createTransition(
                        fromFieldId = candidate.fromFieldId,
                        toFieldId = candidate.toFieldId,
                        coordinate = candidate.coordinate,
                        level = candidate.level,
                        biDirectionalWay = true
                    )
                }.onSuccess { created ->
                    addedTransitions += created
                }.onFailure { cause ->
                    client.logDebug {
                        "[ServerTransitionDetection] Could not create transition " +
                            "${candidate.fromFieldId}->${candidate.toFieldId}: ${cause.message}"
                    }
                    val fallback = runCatching {
                        refreshActiveTransitions(currentFieldId)
                    }.getOrElse { refreshFailure ->
                        client.logDebug {
                            "[ServerTransitionDetection] Could not refresh after create failure: " +
                                refreshFailure.message
                        }
                        emptyList()
                    }
                    candidate.closestMatch(fallback)?.let { transition ->
                        client.connectTransitionToGraph(transition, graph, candidate.roadEnd)
                    }
                }
            }
        }

        val finalFields = client.refreshWorldFields()
        val activeServerTransitions = finalFields
            .flatMap { it.fieldTransitions }
            .distinctBy { it.nodeId }
            .filter { it.fromFieldId == currentFieldId || it.toFieldId == currentFieldId }

        client.retainLocalTransitionsForServerState(
            activeFieldId = currentFieldId,
            activeTransitionIds = activeServerTransitions.mapTo(mutableSetOf()) { it.nodeId }
        )

        val finalMatches = matchOneToOne(required, activeServerTransitions)
        val preferredRoadEndsByNodeId = finalMatches.entries.associate { (candidate, transition) ->
            transition.nodeId to candidate.roadEnd
        }
        activeServerTransitions.forEach { transition ->
            client.connectTransitionToGraph(
                serverTransition = transition,
                graph = graph,
                preferredRoadEnd = preferredRoadEndsByNodeId[transition.nodeId]
            )
        }

        val resolved = activeServerTransitions
        client.logDebug {
            buildString {
                appendLine("Transition redetection for field $currentFieldId")
                appendTransitionSection("Current transitions", resolved, currentFieldId)
                appendTransitionSection("Added transitions", addedTransitions, currentFieldId)
                appendTransitionSection("Removed transitions", removedTransitions, currentFieldId)
            }
        }
        resolved
    }

    /**
     * Assigns every existing transition at most once. Considering closest pairs first
     * prevents two nearby road ends from accidentally reusing the same server node.
     */
    private fun matchOneToOne(
        required: List<RequiredTransition>,
        existing: List<ServerTransition>
    ): Map<RequiredTransition, ServerTransition> {
        val candidates = required.flatMap { requiredTransition ->
            existing
                .filter(requiredTransition::matches)
                .map { existingTransition ->
                    Triple(
                        requiredTransition.distanceTo(existingTransition),
                        requiredTransition,
                        existingTransition
                    )
                }
        }.sortedWith(
            compareBy<Triple<Double, RequiredTransition, ServerTransition>> { it.first }
                .thenBy { it.third.nodeId }
        )

        val matchedRequired = mutableSetOf<RequiredTransition>()
        val matchedExistingIds = mutableSetOf<String>()
        val matches = mutableMapOf<RequiredTransition, ServerTransition>()
        candidates.forEach { (_, requiredTransition, existingTransition) ->
            if (requiredTransition !in matchedRequired && existingTransition.nodeId !in matchedExistingIds) {
                matches[requiredTransition] = existingTransition
                matchedRequired += requiredTransition
                matchedExistingIds += existingTransition.nodeId
            }
        }
        return matches
    }

    private fun RequiredTransition.closestMatch(
        existingTransitions: List<ServerTransition>
    ): ServerTransition? = existingTransitions
        .filter(::matches)
        .minWithOrNull(
            compareBy<ServerTransition> { distanceTo(it) }
                .thenBy { it.nodeId }
        )

    private suspend fun refreshActiveTransitions(currentFieldId: String): List<ServerTransition> =
        client.refreshWorldFields()
            .flatMap { it.fieldTransitions }
            .distinctBy { it.nodeId }
            .filter { it.fromFieldId == currentFieldId || it.toFieldId == currentFieldId }

    private fun StringBuilder.appendTransitionSection(
        title: String,
        transitions: List<ServerTransition>,
        currentFieldId: String
    ) {
        appendLine("$title (${transitions.size}):")
        if (transitions.isEmpty()) {
            appendLine("  (none)")
            return
        }
        transitions.forEach { transition ->
            appendLine("  - ${transition.describeForDebug(currentFieldId)}")
        }
    }

    private fun ServerTransition.describeForDebug(currentFieldId: String): String {
        val incoming = toFieldId == currentFieldId
        val otherFieldId = if (incoming) fromFieldId else toFieldId
        return buildString {
            append("nodeId=").append(nodeId)
            append(", coordinate=(").append(coordinate.x).append(", ").append(coordinate.y).append(")")
            append(", incoming=").append(incoming)
            append(", otherFieldId=").append(otherFieldId)
            append(", fromFieldId=").append(fromFieldId)
            append(", toFieldId=").append(toFieldId)
            append(", biDirectionalWay=").append(biDirectionalWay)
            append(", level=").append(level)
        }
    }
}
