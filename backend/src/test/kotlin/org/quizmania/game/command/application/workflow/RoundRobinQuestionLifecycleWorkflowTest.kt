package org.quizmania.game.command.application.workflow

import io.axoniq.framework.workflow.dsl.api.WorkflowStatus
import io.axoniq.framework.workflow.dsl.kotlin.WorkflowKontext
import io.axoniq.framework.workflow.dsl.kotlin.WorkflowKontextFactory
import io.axoniq.framework.workflow.runtime.test.fixture.WorkflowTestFixture
import org.axonframework.conversion.jackson2.Jackson2Converter
import org.axonframework.eventsourcing.eventstore.EventStorageEngine
import org.axonframework.eventsourcing.eventstore.inmemory.InMemoryEventStorageEngine
import org.axonframework.messaging.commandhandling.gateway.CommandGateway
import org.axonframework.messaging.eventhandling.conversion.DelegatingEventConverter
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.quizmania.game.GAME_PLAYER_1
import org.quizmania.game.GAME_PLAYER_2
import org.quizmania.game.GAME_QUESTION_1
import org.quizmania.game.GAME_UUID
import org.quizmania.game.GameEventFixtures.Companion.playerRemoved
import org.quizmania.game.GameEventFixtures.Companion.questionAsked
import org.quizmania.game.QuestionFixtures.Companion.roundRobinQuestion
import org.quizmania.game.USERNAME_2
import org.quizmania.api.common.GameQuestionMode
import org.quizmania.api.event.QuestionClosedEvent
import org.quizmania.api.event.RoundRobinPlayerEliminatedEvent

class RoundRobinQuestionLifecycleWorkflowTest {
  private val workflow = RoundRobinQuestionLifecycleWorkflow(
    mock<CommandGateway>(),
    DelegatingEventConverter(Jackson2Converter()),
  )
  private val fixture = WorkflowTestFixture.of(
    WorkflowTestFixture.workflowModule(
      WorkflowKontext::class.java,
      { WorkflowKontextFactory() },
      { workflow },
    ),
  ) { configurer ->
    configurer.componentRegistry { registry ->
      registry.registerComponent(EventStorageEngine::class.java) { InMemoryEventStorageEngine() }
    }
  }

  @AfterEach
  fun stopFixture() {
    fixture.then().stop()
  }

  @Test
  fun `eliminated and departed players request completion when no contender remains`() {
    fixture
      .given()
      .publishEvent(roundRobinStarted())
      .executionExists()
      .`when`()
      .publishEvent(RoundRobinPlayerEliminatedEvent(GAME_UUID, GAME_QUESTION_1, GAME_PLAYER_1, 1))
      .publishEvent(playerRemoved(USERNAME_2, GAME_PLAYER_2))
      .executeReturning("completeRoundRobinQuestion", emptyMap<String, Any?>())
      .then()
      .workflowFinished(WorkflowStatus.COMPLETED)
  }

  @Test
  fun `normal question completion stops departure tracking`() {
    fixture
      .given()
      .publishEvent(roundRobinStarted())
      .executionExists()

    fixture.then().waitingIn("questionClosed")

    fixture
      .`when`()
      .publishEvent(QuestionClosedEvent(GAME_UUID, GAME_QUESTION_1))
      .then()
      .workflowFinished(WorkflowStatus.COMPLETED)
  }

  private fun roundRobinStarted() = questionAsked(
    GAME_QUESTION_1, 1, question = roundRobinQuestion(), mode = GameQuestionMode.ROUND_ROBIN,
  ).copy(eligiblePlayerIds = setOf(GAME_PLAYER_1, GAME_PLAYER_2))
}
