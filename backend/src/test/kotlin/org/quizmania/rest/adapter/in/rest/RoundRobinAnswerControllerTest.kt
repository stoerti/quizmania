package org.quizmania.rest.adapter.`in`.rest

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.quizmania.game.GAME_PLAYER_1
import org.quizmania.game.GAME_QUESTION_1
import org.quizmania.game.GAME_UUID
import org.quizmania.game.PLAYER_ANSWER_1
import org.quizmania.game.GameEventFixtures.Companion.questionAnswered
import org.quizmania.game.GameEventFixtures.Companion.questionAsked
import org.quizmania.api.common.GameQuestionMode
import org.quizmania.api.common.RoundRobinQuestion
import org.quizmania.api.common.QuestionType
import org.quizmania.rest.application.domain.Game
import org.quizmania.rest.application.domain.GameStatus
import org.quizmania.rest.port.`in`.FindGamePort
import org.springframework.http.ResponseEntity
import java.time.Instant

class RoundRobinAnswerControllerTest {
  private val games = mock<FindGamePort>()
  private val gameEvents = mock<GameEventsController>()
  private val objectMapper = jacksonObjectMapper().findAndRegisterModules()
  private val controller = RoundRobinAnswerController(games, gameEvents, objectMapper)

  @Test
  fun `answer lookup uses the question snapshot stored in the event stream`() {
    whenever(games.findById(GAME_UUID)).thenReturn(Game(
      gameId = GAME_UUID,
      name = "Game",
      maxPlayers = 10,
      numQuestions = 1,
      creator = "Creator",
      moderator = "Moderator",
      questionTimeout = 0,
      status = GameStatus.STARTED,
      createdAt = Instant.EPOCH,
    ))
    val snapshot = RoundRobinQuestion(
      type = QuestionType.ROUND_ROBIN,
      id = "round-robin",
      phrase = "Name one",
      correctAnswers = listOf("Snapshot answer", "Unused answer"),
    )
    val events = listOf(
      questionAsked(
        GAME_QUESTION_1, 1, question = snapshot, mode = GameQuestionMode.ROUND_ROBIN,
      ),
      questionAnswered(GAME_QUESTION_1, GAME_PLAYER_1, PLAYER_ANSWER_1, "Snapshot answer"),
    ).mapIndexed { index, event ->
      GameEventWrapperDto(
        gameId = GAME_UUID,
        cursor = index.toString(),
        timestamp = Instant.EPOCH,
        eventType = event::class.simpleName!!,
        payload = objectMapper.writeValueAsString(event),
      )
    }
    whenever(gameEvents.getGameEvents(GAME_UUID.toString(), 0)).thenReturn(ResponseEntity.ok(events))

    assertThat(controller.findAnswers(GAME_UUID, GAME_QUESTION_1, "Moderator", "", 20).body)
      .containsExactly(
        RoundRobinAnswerDto("Snapshot answer", "Snapshot answer", true),
        RoundRobinAnswerDto("Unused answer", "Unused answer", false),
      )
  }
}
