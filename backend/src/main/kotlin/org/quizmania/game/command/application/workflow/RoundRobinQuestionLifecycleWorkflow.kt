package org.quizmania.game.command.application.workflow

import io.axoniq.framework.workflow.annotation.Workflow
import io.axoniq.framework.workflow.dsl.api.EventConditions
import io.axoniq.framework.workflow.dsl.api.WorkflowStepResult
import io.axoniq.framework.workflow.dsl.kotlin.Kontext
import io.axoniq.framework.workflow.runtime.association.Associations.associate
import io.axoniq.framework.workflow.runtime.association.PayloadPropertyValueRetriever.payloadProperty
import org.axonframework.messaging.commandhandling.gateway.CommandGateway
import org.axonframework.messaging.core.QualifiedName
import org.axonframework.messaging.eventhandling.conversion.EventConverter
import org.quizmania.api.command.CompleteQuestionIfReadyCommand
import org.quizmania.api.event.PlayerLeftGameEvent
import org.quizmania.api.event.QuestionAskedEvent
import org.quizmania.api.event.QuestionClosedEvent
import org.quizmania.api.event.RoundRobinPlayerEliminatedEvent
import java.util.function.Predicate
import kotlin.time.Duration.Companion.days

/** Closes a round-robin question when every eligible player has either been eliminated or left. */
class RoundRobinQuestionLifecycleWorkflow(
  private val commandGateway: CommandGateway,
  private val eventConverter: EventConverter,
) {

  @Workflow(
    workflowName = "RoundRobinQuestionLifecycle",
    idProperty = "gameQuestionId",
    startOnEventClass = QuestionAskedEvent::class,
    startOnConditions = ["payload:questionMode=ROUND_ROBIN"],
  )
  fun Kontext.run() {
    val asked = requireNotNull(eventConverter.convert(payload, QuestionAskedEvent::class.java)) {
      "Workflow payload could not be converted to QuestionAskedEvent"
    }
    val completed = Predicate<WorkflowStepResult> { it.isCompleted }
    val eventWaitTimeout = 100.days

    val playerResolutions = asked.eligiblePlayerIds.map { playerId ->
      val eliminated = waitForEvent(
        stepName = "eliminated-$playerId",
        eventCondition = EventConditions.fromQualifiedName(
          QualifiedName(RoundRobinPlayerEliminatedEvent::class.java),
          associate(payloadProperty("gameQuestionId"), "=", asked.gameQuestionId)
            .and(payloadProperty("gamePlayerId"), "=", playerId),
        ),
        timeout = eventWaitTimeout,
      )
      val left = waitForEvent(
        stepName = "left-$playerId",
        eventCondition = EventConditions.fromQualifiedName(
          QualifiedName(PlayerLeftGameEvent::class.java),
          associate(payloadProperty("gameId"), "=", asked.gameId)
            .and(payloadProperty("gamePlayerId"), "=", playerId),
        ),
        timeout = eventWaitTimeout,
      )
      anyMatch(completed, eliminated, left)
    }
    val allPlayersResolved = allMatch(completed, *playerResolutions.toTypedArray())
    val questionClosed = waitForEvent(
      stepName = "questionClosed",
      eventCondition = EventConditions.fromQualifiedName(
        QualifiedName(QuestionClosedEvent::class.java),
        associate(payloadProperty("gameQuestionId"), "=", asked.gameQuestionId),
      ),
      timeout = eventWaitTimeout,
    )
    when (anyMatch(completed, allPlayersResolved, questionClosed).matched().first()) {
      allPlayersResolved -> awaitExecute("completeRoundRobinQuestion") { _, _ ->
        commandGateway.send(
          CompleteQuestionIfReadyCommand(asked.gameId, asked.gameQuestionId), Any::class.java,
        ).join()
        emptyMap()
      }
      else -> Unit
    }
  }
}
