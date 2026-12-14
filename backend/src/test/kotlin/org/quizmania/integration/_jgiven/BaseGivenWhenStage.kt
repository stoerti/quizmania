package org.quizmania.integration._jgiven

import com.fasterxml.jackson.databind.ObjectMapper
import com.tngtech.jgiven.Stage
import com.tngtech.jgiven.annotation.ProvidedScenarioState
import com.tngtech.jgiven.annotation.Quoted
import com.tngtech.jgiven.integration.spring.JGivenStage
import io.toolisticon.testing.jgiven.step
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.awaitility.kotlin.untilNotNull
import org.quizmania.api.common.GameConfig
import org.quizmania.api.common.GameId
import org.quizmania.api.common.GameQuestionId
import org.quizmania.api.common.GamePlayerId
import org.quizmania.api.common.QuestionSetId
import org.quizmania.api.common.RoundRobinTurnOutcome
import org.quizmania.rest.adapter.`in`.rest.AnswerDto
import org.quizmania.rest.adapter.`in`.rest.BuzzDto
import org.quizmania.rest.adapter.`in`.rest.BuzzerAnswerDto
import org.quizmania.rest.adapter.`in`.rest.GameCommandController
import org.quizmania.rest.adapter.`in`.rest.GameEventsController
import org.quizmania.rest.adapter.`in`.rest.GameReadController
import org.quizmania.rest.adapter.`in`.rest.NewGameDto
import org.quizmania.rest.adapter.`in`.rest.ResolveRoundRobinTurnDto
import org.quizmania.rest.adapter.`in`.rest.StartRoundRobinQuestionDto
import org.quizmania.rest.application.domain.GameStatus
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.ResponseEntity
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.*
import kotlin.time.Duration.Companion.seconds

@JGivenStage
class BaseGivenWhenStage : Stage<BaseGivenWhenStage>() {

  @Autowired
  private lateinit var gameCommandController: GameCommandController

  @Autowired
  private lateinit var gameReadController: GameReadController

  @Autowired
  private lateinit var gameEventsController: GameEventsController

  @Autowired
  private lateinit var objectMapper: ObjectMapper

  @ProvidedScenarioState
  private lateinit var gameId: GameId

  @ProvidedScenarioState
  private lateinit var gameQuestionId: GameQuestionId

  fun `a game is created by user $`(
    @Quoted username: String,
  ) = `a game is created`(
    username = username, gameConfig = GameConfig(
      maxPlayers = 2,
      questionSetId = TestFixtures.QUESTION_SET_DEFAULT
    )
  )

  fun `a moderated game is created by user $`(
    @Quoted username: String,
    questionSetId: QuestionSetId = TestFixtures.QUESTION_SET_DEFAULT
  ) = `a game is created`(
    username = username, gameConfig = GameConfig(
      maxPlayers = 2,
      questionSetId = questionSetId
    ),
    moderated = true
  )

  fun `a collective game is created by user $`(@Quoted username: String) = `a game is created`(
    username = username,
    gameConfig = GameConfig(maxPlayers = 2, questionSetId = TestFixtures.QUESTION_SET_E2E_COLLECTIVE),
  )

  fun `a buzzer game is created by moderator $`(@Quoted username: String) = `a game is created`(
    username = username,
    gameConfig = GameConfig(maxPlayers = 2, questionSetId = TestFixtures.QUESTION_SET_E2E_BUZZER),
    moderated = true,
  )

  fun `a sorting game is created by user $`(@Quoted username: String) = `a game is created`(
    username = username,
    gameConfig = GameConfig(maxPlayers = 1, questionSetId = TestFixtures.QUESTION_SET_E2E_SORT),
  )

  fun `a round robin game is created by moderator $`(@Quoted username: String) = `a game is created`(
    username = username,
    gameConfig = GameConfig(maxPlayers = 3, questionSetId = TestFixtures.QUESTION_SET_E2E_ROUND_ROBIN),
    moderated = true,
  )

  fun `a game is created`(
    username: String,
    gameConfig: GameConfig,
    moderated: Boolean = false
  ) = step {
    gameId = exchangeSuccessfully {
      gameCommandController.createGame(
        username,
        NewGameDto(
          UUID.randomUUID().toString(),
          gameConfig,
          moderated
        ),
      )
    }.let { UUID.fromString(it) }

    await atMost 10.seconds untilAsserted {
      executeSuccessfully { gameReadController.get(gameId) }
    }
  }

  fun `the game starts`(synchronizeWithProjection: Boolean = false) = step {
    executeSuccessfully { gameCommandController.startGame(gameId) }

    await atMost 10.seconds untilAsserted {
      val questionAsked = gameEventsController.getGameEvents(gameId.toString(), 0).body!!
        .lastOrNull { it.eventType == "QuestionAskedEvent" }
      assertThat(questionAsked).isNotNull
      gameQuestionId = UUID.fromString(
        objectMapper.readTree(questionAsked!!.payload).get("gameQuestionId").asText()
      )
    }

    if (synchronizeWithProjection) {
      await atMost 10.seconds untilAsserted {
        val game = exchangeSuccessfully { gameReadController.get(gameId) }
        assertThat(game.status).isEqualTo(GameStatus.STARTED)
      }
    }
  }

  fun `user $ joins the game`(@Quoted username: String, synchronizeWithProjection: Boolean = false) = step {
    executeSuccessfully { gameCommandController.joinGame(gameId, username) }

    if (synchronizeWithProjection) {
      await atMost 10.seconds untilAsserted {
        val game = exchangeSuccessfully { gameReadController.get(gameId) }
        assertThat(game.players.filter { it.name == username }).isNotEmpty
      }
    }
  }

  fun `user $ leaves the game`(@Quoted username: String) = step {
    executeSuccessfully { gameCommandController.leaveGame(gameId, username) }
  }

  fun `user $ answers the current question`(@Quoted username: String) = step {
    answerCurrentQuestion(username, "integration answer")
  }

  fun `user $ answers the current question with $`(@Quoted username: String, @Quoted answer: String) = step {
    answerCurrentQuestion(username, answer)
  }

  fun `user $ buzzes the current question`(@Quoted username: String) = step {
    executeSuccessfully {
      gameCommandController.buzzQuestion(
        gameId,
        username,
        BuzzDto(gameQuestionId, OffsetDateTime.now(ZoneOffset.UTC)),
      )
    }
  }

  fun `users $ then $ buzz the current question`(@Quoted first: String, @Quoted second: String) = step {
    val firstTimestamp = OffsetDateTime.now(ZoneOffset.UTC)
    executeSuccessfully { gameCommandController.buzzQuestion(gameId, first, BuzzDto(gameQuestionId, firstTimestamp)) }
    executeSuccessfully {
      gameCommandController.buzzQuestion(gameId, second, BuzzDto(gameQuestionId, firstTimestamp.plusNanos(100_000_000)))
    }
  }

  fun `the moderator marks the buzzer answer as $`(answerCorrect: Boolean) = step {
    executeSuccessfully {
      gameCommandController.buzzerAnswerQuestion(gameId, BuzzerAnswerDto(gameQuestionId, answerCorrect))
    }
  }

  fun `the moderator starts round robin in order $`(@Quoted usernames: List<String>) = step {
    executeSuccessfully {
      gameCommandController.startRoundRobinQuestion(
        gameId, gameQuestionId, moderatorUsername(), StartRoundRobinQuestionDto(usernames.map(::playerId)),
      )
    }
  }

  fun `the moderator accepts round robin answer $`(@Quoted answer: String) = step {
    executeSuccessfully {
      gameCommandController.resolveRoundRobinTurn(
        gameId, gameQuestionId, moderatorUsername(),
        ResolveRoundRobinTurnDto(nextRoundRobinTurn(), RoundRobinTurnOutcome.ACCEPT_ANSWER, answer),
      )
    }
  }

  fun `the moderator eliminates the current round robin player`() = step {
    executeSuccessfully {
      gameCommandController.resolveRoundRobinTurn(
        gameId, gameQuestionId, moderatorUsername(),
        ResolveRoundRobinTurnDto(nextRoundRobinTurn(), RoundRobinTurnOutcome.ELIMINATE),
      )
    }
  }

  private fun moderatorUsername(): String = gameReadController.get(gameId).body!!.moderator!!

  private fun playerId(username: String): GamePlayerId = await atMost 10.seconds untilNotNull {
    gameReadController.get(gameId).body!!.players
      .singleOrNull { it.name == username }
      ?.id
  }

  private fun nextRoundRobinTurn(): Int {
    val events = gameEventsController.getGameEvents(gameId.toString(), 0).body.orEmpty()
    return events.count {
      if (it.eventType == "RoundRobinPlayerEliminatedEvent") {
        objectMapper.readTree(it.payload).path("gameQuestionId").asText() == gameQuestionId.toString()
      } else if (it.eventType == "QuestionAnsweredEvent") {
        objectMapper.readTree(it.payload).path("gameQuestionId").asText() == gameQuestionId.toString()
      } else false
    } + 1
  }

  private fun answerCurrentQuestion(username: String, answer: String) {
    executeSuccessfully {
      gameCommandController.answerQuestion(
        gameId,
        username,
        AnswerDto(gameQuestionId, answer, OffsetDateTime.now(ZoneOffset.UTC)),
      )
    }
  }

  private fun <T> exchangeSuccessfully(function: () -> ResponseEntity<T>): T {
    val response = function()
    assertThat(response.statusCode.is2xxSuccessful).isTrue()
    assertThat(response.body).isNotNull

    return response.body!!
  }

  private fun executeSuccessfully(function: () -> ResponseEntity<*>) {
    val response = function()
    assertThat(response.statusCode.is2xxSuccessful).isTrue()
  }
}
